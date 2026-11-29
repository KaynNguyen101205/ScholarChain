# Elasticity experiment (demonstration items 19 and 20)

Status: AUTHORED AND VALIDATED OFFLINE ONLY (`terraform fmt -check` and `terraform validate` pass; no provider-backed plan, nothing applied). Run results, if any, are in `docs/evidence/elasticity-*`. If that directory does not exist, the experiment was not run and items 19 and 20 are not evidenced.

What it creates (one apply, one run id): the same no-NAT network additions as `demo-h2s` (endpoint security group and five interface endpoints), one EMR cluster (primary, one core node, one task group, all `m5.xlarge`, no bootstrap action, no step), and one CloudWatch dashboard. It reads the existing VPC, subnet, security groups and roles and changes none of them. It does not touch `demo-h2s`, the pinned artifacts or any store. It cannot coexist with a live `demo-h2s` apply: both create interface endpoints with private DNS for the same services in the same VPC, so the second apply fails on a DNS conflict. Before the apply, run `scripts/ohio-inventory.sh` and confirm that no demo cluster is active and that no `demo-h2s` root is still applied (its endpoints are removed by its own teardown).

The instance role is used as it is, without the inline policy that `demo-h2s/iam.tf` adds (that policy only grants access to the project bucket, which this cluster never uses). There is no `log_uri`, so a failed step leaves only the failure details of `aws emr describe-step`. That boot works on the bare role is not verified; the first run shows it.

Bounds: the task group starts at 1 or 2 nodes and the owner stays at 3 or fewer (a convention; nothing enforces it); auto-termination after the idle timeout (default 1800 s, at most 3600 s); teardown by the owner (below). Expected cost for about 45 minutes: a few US dollars at most (3 to 5 nodes of m5.xlarge plus five interface endpoints). The real figure comes only from Cost Explorer afterwards.

EMR publishes cluster metrics every five minutes, so each state (1 task node, 3 task nodes, back to 1) must be held for at least 15 minutes to show as several data points.

## Owner steps (every AWS command is typed by the owner; read each plan summary first)

1. Copy `variables.tfvars.example` to a file outside the repository and fill the same identifiers as the last demo run (the `demo.auto.tfvars` of `demo-h2s`). Use a fresh `demo_run_id`. Set `TF_VAR_account_id` to the real 12-digit account (this root has no default for it, so a missing value fails the plan). This root uses no bucket.
2. `terraform init`, then a saved plan of this root. Expected: 0 to change, 0 to destroy; additions are one security group, two ingress rules, five interface endpoints, one cluster, one instance group, one dashboard (11 resources). Anything else, stop and send the summary.
3. After the plan is accepted, the owner applies it. Note the outputs `cluster_id` and `task_instance_group_id`, and the UTC time as START.
4. Wait until the cluster is WAITING (about 10 minutes). Add a load that keeps YARN busy, twice, from the owner's terminal, for example a Hadoop MapReduce example step (`hadoop-mapreduce-examples.jar pi` with many maps) added with `aws emr add-steps`; size it so that it keeps running for the whole 15-minute hold of step 5 (add a second step if it ends early; the load is not sized or tested here). Hold 15 minutes at 1 task node.
5. Scale out: resize the task instance group to 3 nodes (`aws emr modify-instance-groups --instance-groups InstanceGroupId=<id>,InstanceCount=3`). Hold 15 minutes while the load runs.
6. Scale in: first let the load finish (a resize with running containers makes EMR wait for YARN to decommission the nodes, which can take much longer than 15 minutes; the wait time is not configured here and not verified). Then resize the task group back to 1 and hold 15 minutes. Note END time.
7. Run `collect-evidence.sh` (read-only) with START and END; it writes the metric series, instance groups, instances and steps to a new directory. Open the dashboard in the console for the screenshot.
8. If the idle timeout ended the cluster before the teardown, the destroy plan will show the cluster already terminated; read it and send the summary if it shows anything else. Tear down this root with the owner-typed destroy (plan first, then apply of the saved destroy plan), then take an inventory with `scripts/ohio-inventory.sh`.

`summarize-evidence.py EVIDENCE_DIR` prints, offline, the minimum and maximum of each node metric in each phase window and whether scale-out and scale-in are visible in the metric itself. It was tested only on synthetic data kept outside the repository; its output on real data has not been seen.

## What counts as evidence, and what does not

Evidence: metric files with data points that rise from 1 to 3 task nodes and fall back (`TaskNodesRunning`, `MRTotalNodes`), instance records with start and end times, the dashboard screenshot, the step records. A resize typed by the owner is manual scaling, and it must be called that: it shows that the cluster scales out and in and that the metrics follow, not that an automatic policy exists. This root defines no managed scaling or autoscaling policy.

Saved plan files (`*.tfplan`), local state and tfvars must stay out of Git; check `git status` before any commit.
