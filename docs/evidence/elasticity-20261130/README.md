# Elasticity experiment, run `elasticity-20261130-01` (2026-11-29 evening, Chicago time)

Result in one paragraph: a **manual** resize of the task group of one EMR cluster was run once. The task group went from 1 to **2** nodes (the request was 3), and back to 1. The third node was **refused by the EC2 vCPU quota** (16 vCPU; four `m5.xlarge` nodes use all of it). This is not an autoscaling policy: the owner typed every resize, and no managed scaling or target tracking was configured. The failure-and-recovery phase (F) was **not run**. One run, no repetitions.

The experiment was written down first: [experiments/manifests/elasticity-b-20261130.yaml](../../../experiments/manifests/elasticity-b-20261130.yaml) (commit made before any resource existed; its status field stays `PLANNED` and is not edited afterwards) and the load step [load-tests/emr-yarn-load-step.json](../../../load-tests/emr-yarn-load-step.json). The infrastructure is the Terraform root [infra/emr-b2/elasticity-exp](../../../infra/emr-b2/elasticity-exp/) (11 resources, plan `11 to add, 0 to change, 0 to destroy`, also `0 to add, 0 to change, 11 to destroy` at teardown).

## What was run (all times UTC, from the marker files in `raw-first/`)

| Time | Event | Marker file |
|---|---|---|
| 02:16:16 | apply finished, cluster `WAITING` shortly after | `START.txt` |
| 02:18:16 | load step `s-1006040SIUK5JH8C8MN` (Hadoop `pi` loop) submitted, phase A, 1 core + 1 task | `A-start.txt`, `STEP.txt` |
| 02:33:23 | task group resized to 3, phase B | `B-start.txt` |
| 02:49:07 | check: 2 task nodes running, step running | `B-check1.txt` |
| 02:52:15 | check: EC2 lists 4 running nodes; the third task node was never launched | `B-check2.txt` |
| 02:56:14 | load cancel requested, task group resized to 1, phase C | `C-start.txt` |
| 02:58:46 | task nodes running = 1 | `C-reached1.txt` |
| 03:04:04 | end marker, evidence collection started (collection ran about 5 minutes later) | `END.txt` |
| 03:19:59 | second, supplementary collection into `raw-late/` | `raw-late/LATE-collect.txt` |
| 03:30:08 | inventory after teardown | `ohio-inventory-after-elasticity-20261130.txt` |

## What the measurements show (CloudWatch, `AWS/ElasticMapReduce`, period 300 s, maximum per point)

Each point is the 5-minute window that starts at the time shown. From `raw-late/` (collected last, so it holds all 13 points):

| Metric | 02:16 | 02:21 | 02:26 | 02:31 | 02:36 | 02:41 | 02:46 | 02:51 | 02:56 | 03:01 | 03:06 | 03:11 | 03:16 |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| TaskNodesRunning | 1 | 1 | 1 | 1 | 2 | 2 | 2 | 2 | 2 | 1 | 1 | 1 | 1 |
| MRActiveNodes | 2 | 2 | 2 | 2 | 3 | 3 | 3 | 3 | 3 | 2 | 2 | 2 | 2 |
| MRTotalNodes | 1 | 2 | 2 | 2 | 2 | 3 | 3 | 3 | 3 | 3 | 3 | 2 | 2 |
| ContainerAllocated | 7 | 7 | 7 | 7 | 11 | 11 | 11 | 11 | 11 | 0 | 0 | 0 | 0 |

- **Scale-out is visible, to 2 task nodes and not to 3.** `TaskNodesRunning` 1 to 2, `MRActiveNodes` 2 to 3. `ContainerAllocated` rose from 7 to 11 while 54 to 58 containers stayed pending, so the workload was larger than the capacity at every point of phases A and B.
- **Scale-in is visible in `TaskNodesRunning` and `MRActiveNodes`** from the 03:01 point. `MRTotalNodes` stayed at 3 until the 03:11 point and then fell to 2, about 8 to 13 minutes after the resize. Why it lags is **not established** here.
- Phase C in the first collection (`raw-first/`, window ending at `END.txt`) has only one point; the later points are in `raw-late/`. Both folders are kept and neither was edited. The offline summary of `raw-first/` made by `infra/emr-b2/elasticity-exp/summarize-evidence.py` reports: TaskNodesRunning A=1, B=2, C=1, scale-out and scale-in visible; MRTotalNodes A=2, B=3, C=3, scale-in not visible in that window.
- The point labelled 02:16 is the first one after the cluster existed; `MRTotalNodes` there (1) and `MRActiveNodes` (2) differ, which was not investigated.
- Correction (added 2026-11-30 after the failure run, see `docs/evidence/failure-20261130/README.md`): the `Maximum` statistic of these EMR metrics behaves like one sample per 5-minute window, not like the largest value seen inside it, so a change inside a window can appear one point late or be missed. The raw files are unchanged.
- A point is the maximum over a 5-minute window, so a resize that happens inside a window appears one point late. The phase windows of the summary use the point's start time, so the window of phase B starts one point after `B-start`.

## What the experiment does not show

- **H1 (3 task nodes after the resize): NOT shown.** The request was refused for the third node. The group state was `Suspended` and the console message read: "The request to create the EMR cluster or add EC2 instances to it failed. The number of vCPUs for instance type m5.xlarge exceeds the EC2 service quota for that type." Quota check by the owner: `Running On-Demand Standard instances: 16.0` vCPU. No quota increase was requested; the run was not retuned.
- **H3 (failure and recovery): NOT run.** With the group suspended, a replacement after terminating a node would not have been a clean test. Experiment F of the course (retry, dead-letter, idempotency, recovery) is not covered by this run.
- No automatic policy: nothing here shows managed scaling, ECS target tracking, SQS backlog scaling or any other automatic behavior. Experiments C, D and E of the course (queue, query load, query modes) are not run.
- One run, no repetition, one workload (a Hadoop example job), no cost measured here. The cost comes from the Cost Explorer export, not from this file.

## Deviations from the manifest (all by the run itself, none hidden)

1. The task group could not reach 3 nodes (quota above), so phase B held 2 task nodes for most of its length.
2. The owner pressed Ctrl+C on the waiting loop about 5 minutes before the 20-minute limit the instructions gave. It only stopped the loop; the resize had already been sent.
3. In phase C the resize was sent while the load step was still `CANCEL_PENDING` (the wait loop written by the orchestrator did not wait for that state). The step ended `CANCELLED`, and the task group fell to 1 node within 2 minutes 32 seconds.
4. Phase C was held about 5 minutes instead of 15 before collection; a second collection about 15 minutes later (`raw-late/`) covers the rest of the window.
5. The runbook used a command that does not exist (`aws emr list-instance-groups`) at the start; it was replaced by `list-instances` before phase B, and the collector script was fixed. The file `instance-groups.json` of the manifest is therefore absent.
6. The orchestrator's first summary script failed on local-time stamps (`-06:00`); the script was fixed and the raw files were not touched.
7. Phase F was skipped as described above.

## Teardown

The destroy plan listed exactly the 11 resources (dashboard, EMR cluster, task group, endpoint security group and its two rules, five interface endpoints `ec2`, `elasticmapreduce`, `logs`, `monitoring`, `sts`), no IAM, S3, VPC or table. The inventory taken at 2026-11-30T03:30:08Z ([file](ohio-inventory-after-elasticity-20261130.txt)) shows no EMR cluster, NAT gateway, Elastic IP, graph, ECS or OpenSearch resource. The retained items are the same as before the experiment (the run 06 store, the `o1-count` table and vector bucket, and the two S3 buckets; see the README section "Cleanup"). The terminal output the owner pasted ends with `Apply complete! Resources: 0 added, 0 changed, 11 destroyed.` (the five endpoints took about 2 minutes 15 seconds each), and the two follow-up lists the owner typed (active EMR clusters; endpoints tagged with this run id) printed nothing. The inventory script does not list VPC endpoints; the endpoint list is the owner's pasted terminal output, not a file in this folder.

## Files

- `raw-first/`: first collection (`cluster.json`, `instances.json`, `steps.json`, `list-metrics.json`, ten `metric-*.json`, marker files, `apply.log`, `SHA256SUMS.txt`). Account numbers were masked by the collector.
- `raw-late/`: supplementary collection, same layout, plus `LATE-collect.txt`.
- `dashboard-screenshot-20261130-0319Z.png`: the CloudWatch dashboard `scholarchain-elasticity-elasticity-20261130-01`, UTC, range 01:45 to 03:15, taken at 21:19 local time (before teardown, which deletes the dashboard). It is a picture; the numbers above come from the JSON files.
- `elasticity-plot.svg`: the two panels (nodes; containers and applications) drawn offline from the 13 points of `raw-late/` and the marker files of `raw-first/` by [plot-evidence.py](../../../infra/emr-b2/elasticity-exp/plot-evidence.py) (`python3 -I plot-evidence.py raw-late raw-first elasticity-plot.svg`). It adds no data: each point is the CloudWatch maximum of a 5-minute window, drawn at its start; dashed lines are the marker files.
- `ohio-inventory-after-elasticity-20261130.txt`: inventory after teardown, account numbers masked.
- `SUMMARY.md`: output of `summarize-evidence.py` on `raw-first/`.
