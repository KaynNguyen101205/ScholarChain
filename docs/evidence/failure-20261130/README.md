# Failure-and-recovery experiment, run `failure-20261130-01` (2026-11-29 evening, Chicago time)

Result in one paragraph: on one EMR cluster in Ohio (1 primary, 1 core, 1 task node) with a Hadoop load step running, the **one task node was terminated by hand** through EC2. EMR **created a replacement node by itself**, and the **load step stayed `RUNNING` at every poll**. The number of task nodes in `RUNNING` state was 0 for about 2 minutes (poll log) and was back to 1 about **3 minutes 19 seconds after the termination** (first poll that showed it, 04:25:25Z). This is **one run and one failure type** (loss of the task node). It does not show recovery from loss of the primary or core node, a network fault, or a data fault. The cluster was destroyed afterwards.

The experiment was written down first: [experiments/manifests/failure-f-20261130.yaml](../../../experiments/manifests/failure-f-20261130.yaml) (committed and pushed before any resource existed; its status field stays `PLANNED` and was not edited). The step-by-step procedure was [infra/emr-b2/elasticity-exp/RUNBOOK-F.md](../../../infra/emr-b2/elasticity-exp/RUNBOOK-F.md). Every AWS and Terraform command was typed by the owner; the orchestrating agent ran none.

## What was run (all times UTC, from the marker files in `raw/`)

| Time | Event | File |
|---|---|---|
| 04:03:41 | apply finished (11 resources added), cluster `WAITING` shortly after | `START.txt`, `apply.log` |
| 04:11:33 | load step `s-05640446ZZKG29Y3F7Q` (Hadoop `pi` loop) submitted, phase A; three nodes `RUNNING` | `A-start.txt`, `STEP.txt` |
| 04:21:23 | the task node `i-069cab340adae7a14` was the only task instance in `RUNNING` | `F-target.txt` |
| 04:22:06 | that instance terminated with `aws ec2 terminate-instances` (accepted, state `shutting-down`) | `F-start.txt` |
| 04:22:14 to 04:42:10 | 45 polls of task-node counts and step state | `F-poll.log` |
| 04:23:09 | first poll with 0 task instances in any active state | `F-poll.log` |
| 04:24:04 | task instance count back to 1 (not yet `RUNNING`) | `F-poll.log` |
| 04:25:25 | first poll with 1 task node `RUNNING` again | `F-poll.log` |
| about 04:43 | load cancel requested, step ended `CANCELLED` (read back after the cancel) | owner terminal, `steps.json` |
| 04:44:00 | end marker | `END.txt` |
| about 04:56:40 | evidence collection (one collection, see deviations) | `raw/` |
| 05:03:13 | inventory after teardown | `ohio-inventory-after-failure-20261130.txt` |

Final instance list (`F-final-instances.txt`): the terminated node `i-069cab340adae7a14` is `TERMINATED`, reason code `INSTANCE_FAILURE`, message "User terminated the instance."; a **different** node `i-01915d90da2f304b9` is `RUNNING`. The replacement was not requested by the owner.

## Poll log (every line, task nodes by state, load step)

Sampling was one round about every 27 seconds, not every 20 (each round makes three AWS calls). From `F-poll.log`:

| Time | task active | task running | step |
|---|---|---|---|
| 04:22:14, 04:22:42 | 1 | 1 | RUNNING |
| 04:23:09, 04:23:36 | 0 | 0 | RUNNING |
| 04:24:04, 04:24:30, 04:24:57 | 1 | 0 | RUNNING |
| 04:25:25 to 04:42:10 (all 38 later polls) | 1 | 1 | RUNNING |

## What the measurements show (CloudWatch, `AWS/ElasticMapReduce`, period 300 s)

Each point is the 5-minute window that starts at the time shown (the offsets are :03, :08, :13 and so on because the cluster started at 04:03). One collection, from `raw/`:

| Metric | 04:03 | 04:08 | 04:13 | 04:18 | 04:23 | 04:28 | 04:33 | 04:38 | 04:43 | 04:48 | 04:53 |
|---|---|---|---|---|---|---|---|---|---|---|---|
| TaskNodesRunning | 1 | 1 | 1 | 1 | **0** | 1 | 1 | 1 | 1 | 1 | 1 |
| MRActiveNodes | 2 | 2 | 2 | 2 | 2 | 3 | 3 | 2 | 2 | 2 | 2 |
| MRTotalNodes | 1 | 2 | 2 | 2 | 2 | 3 | 3 | 2 | 2 | 2 | 2 |
| CoreNodesRunning | 1 | 1 | 1 | 1 | 1 | 1 | 1 | 1 | 1 | 1 | 1 |
| AppsRunning | 0 | 1 | 1 | 1 | 1 | 1 | 1 | 1 | 1 | 0 | 0 |
| ContainerAllocated | 0 | 7 | 7 | 7 | 10 | 7 | 7 | 7 | 7 | 0 | 0 |
| ContainerPending | 0 | 58 | 58 | 58 | 58 | 58 | 58 | 58 | 63 | 0 | 0 |
| IsIdle | 1 | 1 | 1 | 1 | 0 | 0 | 0 | 0 | 1 | 1 | 1 |

(The values were read from `raw/metric-*.json` and are the `Maximum` statistic. The offline summary of the phase windows is in [SUMMARY.md](SUMMARY.md); the plot [failure-plot.svg](failure-plot.svg) is drawn from the raw files by `plot-evidence.py`. The dashboard screenshot [dashboard-screenshot-failure-20261130-0453Z.png](dashboard-screenshot-failure-20261130-0453Z.png) was taken before the teardown because the teardown deletes the dashboard.)

## Hypotheses of the manifest, against the data

| Id | Statement (short) | Result |
|---|---|---|
| H3 | after the task instance is terminated, EMR provisions a replacement and TASK `RUNNING` returns to 1 within 20 minutes | **Shown in this run.** Back to 1 at 04:25:25Z, about 3 min 19 s after the termination. One run only. |
| H4 | the load step is still `RUNNING` after the loss and after the replacement | **Shown in this run.** `RUNNING` at all 45 polls. Whether individual MapReduce jobs inside the loop were retried is **not measured**. |
| H5 | `TaskNodesRunning` in CloudWatch drops below 1 and returns to 1, at 5-minute granularity | **Shown.** The 04:23 point is 0 and the 04:28 point is 1. |

## How to read the numbers (and one correction)

- The CloudWatch value in a window behaves like **one sample per 5 minutes**, not like the largest value inside the window: the 04:23 window (04:23 to 04:28) contains the time when the replacement was already `RUNNING` (04:25:25), yet the point is 0. The 20-second poll log is therefore the finer record, and the table above should not be read as "the maximum over the window". This also applies to the statements about the earlier elasticity run (`docs/evidence/elasticity-20261130/`): there too, a point is one sample of the metric.
- `MRActiveNodes` and `MRTotalNodes` rose to **3** at the 04:28 and 04:33 points and went back to 2 at 04:38, with the cluster at 3 EC2 nodes before and after. I did **not** explain this. A possible reading is that the lost node was still counted by YARN while the replacement had joined; the data here does not decide it.
- `IsIdle` was 0 from the 04:23 point to the 04:38 point and 1 at 04:43 and later, which matches the load step running and then being cancelled.

## Deviations from the manifest and the runbook

1. **About 8 minutes between `START.txt` (04:03:41) and `A-start.txt` (04:11:33)**: the cluster was idle and the owner submitted the load step later than planned. Phase A therefore has 10 minutes of load, as planned, but it started later.
2. **Poll interval about 27 s instead of 20 s** (three AWS calls per round plus the 20 s sleep). The 45 rounds took 20 minutes of wall-clock time as planned.
3. **Only one evidence collection, not two.** The runbook asked for a second, later collection. It was skipped because the one taken at about 04:56:40 already holds the points up to 04:53, after the load ended, so a second one would not have added a phase. There is no `raw-late/` for this run.
4. **Load cancel time** was taken from the terminal and from `steps.json` (state `CANCELLED`), not from a marker file.
5. The destroy plan list (11 resources, 0 account-number placeholders) was read before the apply. The apply printed `Apply complete! Resources: 0 added, 0 changed, 11 destroyed.` (the three endpoints shown took 2 min 26 s each); the two read-back lists (active clusters, tagged endpoints) printed nothing; the inventory file is the after-teardown record. The full terminal output of the apply was not saved to a file, only the last 8 lines were pasted.

## What the experiment does not show

- Recovery from loss of the primary or the core node, a network fault, or a data fault. Only the task node was terminated.
- Anything about repeats. One run, one failure, no statistics.
- Retry or dead-letter behaviour of a data pipeline, idempotency, or recovery of stores: Step Functions and SQS are not deployed in this project.
- That a replacement always appears. EMR's handling of an unhealthy node is configured as `false` for this cluster; what happened here is the behaviour for a **terminated** task instance in an instance group, observed once.
- A cost figure. The estimate is a few dollars; the real figure is to come from the Cost Explorer export.

## Raw files and integrity

`raw/` holds the files written by `collect-evidence.sh` plus the marker files, the poll log and `apply.log`. `raw/SHA256SUMS.txt` was written at collection time and verifies (`sha256sum -c`: 0 files differ). The files contain no account number (checked with a search for it; the apply log and instance ids carry none).

## Teardown

Destroy plan: `Plan: 0 to add, 0 to change, 11 to destroy` (dashboard, cluster, task group, endpoint security group with its two ingress rules, five interface endpoints), reviewed before it was applied, then `Apply complete! Resources: 0 added, 0 changed, 11 destroyed.`; the inventory taken afterwards (`ohio-inventory-after-failure-20261130.txt`) lists none of them. What remains in the account is what the project README lists as retained on purpose (the `o1-count` table and S3 Vectors bucket, and two S3 buckets).
