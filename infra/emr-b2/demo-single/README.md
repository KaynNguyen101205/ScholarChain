# EMR single-run demo root (Ohio)

Status: LOCAL CANDIDATE. Authored by `infra-engineer`. Never applied. The owner types apply and destroy.

One bounded EMR run in account `123456789012`, `us-east-2`: the pinned graph job (`CollabGraphJob`) and then the R4 verifier (`CollabEdgeEvidenceVerifier`) over the real J09 sample and the J11 resolution run, on 1 primary + 2 core `m5.xlarge`, EMR `7.14.0`. It is a separate root. It does not touch the O-line packages, state or Terraform, and it uses **no EventBridge Scheduler, no Lambda, no Bedrock, no Neptune, no DynamoDB and no KMS**. The organization SCP that denies `scheduler:CreateSchedule` is respected as written; nothing here recreates that capability by another service.

## What it creates (10 resources) and what it only reads

Creates, all removed by this root's destroy. Tag `scholarchain:demo-run-id` (also set through the provider `default_tags`) is carried by the resources that can carry tags: the internet gateway, subnet, route table, EIP, NAT gateway and cluster. **`aws_route` (both), `aws_route_table_association` and the inline IAM policy cannot carry tags.** They are found by the read-only commands in "State loss".

| # | Resource | Purpose |
|---|---|---|
| 1-7 | `aws_internet_gateway`, `aws_subnet`, `aws_route_table`, `aws_route_table_association`, `aws_route` (egress to IGW), `aws_eip`, `aws_nat_gateway` | The temporary NAT egress, same shape the O32 cluster proved |
| 8 | `aws_route.private_default_via_nat` | ONE default route added to the existing private route table. Fails closed if one already exists. |
| 9 | `aws_iam_role_policy.ec2_demo` | ONE inline policy `b2-demo-single-<demo_run_id>` on the existing EC2 role (see "IAM"). Not taggable. |
| 10 | `aws_emr_cluster.demo` | The cluster and its two steps, declared directly (no CloudFormation, no `DeletionPolicy: Retain`) |

Reads only (data sources, no change): the VPC, the private subnet and its route table, the three EMR security groups, the EMR service role, the EC2 role and its instance profile, the caller identity. The bucket, its policy, the VPC, the subnets, the security groups, the roles and the instance profile are NOT modified.

## Stop design (in policy, honest about its limits)

1. **Auto-termination:** `auto_termination_policy.idle_timeout = 300` s. EMR ends an idle cluster.
2. **`keep_job_flow_alive_when_no_steps = false`:** the cluster ends after the last step.
3. **Steps:** both are `ActionOnFailure = TERMINATE_CLUSTER`, and each command is `bash -c 'timeout -k 30 <N> spark-submit ...'` (graph 900 s, R4 600 s). EMR steps have no native timeout, so the `timeout` wrapper is the bound. When it fires, the step exits 124, FAILS, and `TERMINATE_CLUSTER` ends the whole cluster, including any YARN application a cluster-mode `spark-submit` left behind. R4 never starts after a failed graph step.
4. **Owner-typed hard stop** at the deadline, the control of last resort. The orchestrator and this agent cannot type it. Two forms, because the cluster id exists only once the apply command has returned outputs:
   - **By id** (outputs available): the `owner_hard_stop_command` output.
   - **By name** (fallback, no outputs needed; the cluster name is `scholarchain-demo-<demo_run_id>` and is known before apply). In a SECOND terminal:

```text
aws emr list-clusters --active --region us-east-2 --profile scholarchain-ohio --query "Clusters[?Name=='scholarchain-demo-<demo_run_id>'].[Id,Status.State]" --output text
aws emr terminate-clusters --cluster-ids <id printed above> --region us-east-2 --profile scholarchain-ohio
```

**Apply blocks.** The apply command returns only after the cluster reaches `RUNNING` or `WAITING` (the provider waits). With `keep_job_flow_alive_when_no_steps = false` and a step that fails fast, the cluster can end before the provider sees it up, so apply may error and print NO outputs. The cluster was still created: the destroy path below works from the state (a resource that failed to create is kept in state as tainted, so destroy finds it), and the by-name recipe stops it by hand. While apply is blocked, do not rely on the outputs; keep a second terminal ready with the by-name recipe filled in. Do not interrupt a blocked apply to "get the id": use the second terminal.


What these layers do NOT cover: the bootstrap action (J11 localization). Its own limit is 2715 s inside the pinned bootstrap, and EMR provisioning time is not controlled by any step setting. A hang in provisioning or bootstrap is stopped only by layer 4. Auto-termination does not count a cluster that is not yet running. That is why the hard deadline is measured from the start of apply, not from the first step.

Hard deadline: **60 minutes after the apply starts** (T0 = the moment you press enter on the apply command; write the wall-clock deadline down first). Typical timeline: provisioning 5 to 8 min, bootstrap 2 to 5 min, graph up to 15 min, R4 up to 10 min, so about 25 to 40 min. If the cluster is not `TERMINATED` at the deadline, type the stop by id (the `owner_hard_stop_command` output) or by name (recipe above):

```text
aws emr terminate-clusters --cluster-ids <cluster_id> --region us-east-2 --profile scholarchain-ohio
```

## Cost estimate (not a price list; rates are the unverified P15 worksheet inputs in `OHIO-SHAPE.md`)

| Item | Rate | Bound |
|---|---|---|
| 3 x m5.xlarge EC2 | 3 x 0.192 = 0.576 USD/h | |
| EMR fee | 3 x 0.048 = 0.144 USD/h | |
| EBS gp3, 3 x (32 root + 64 data) GiB | about 0.03 USD/h | |
| **Cluster subtotal** | **about 0.75 USD/h** (below the 1.1 USD/h bound) | |
| NAT 0.045 + EIP 0.005 | 0.05 USD/h (below the 0.1 USD/h bound) | |
| NAT data 0.045 per GB | | assume at most 5 GB, 0.23 USD once |
| **60-minute worst case** | | **about 1.0 USD** (0.75 + 0.05 + 0.23) |
| Typical 25 to 40 min | | about 0.5 to 0.8 USD |

**After the cluster ends, the NAT and EIP keep billing about 0.05 USD/h (1.2 USD/day) until the destroy is applied.** Run the destroy right after the evidence is collected. Retained S3 output is a few MB.

## Network decision

NAT, same shape as O32. The S3 gateway endpoint already exists and carries S3. Everything else EMR nodes call (EMR, STS, CloudWatch and similar) would need several interface endpoints, each billed per hour per AZ at about the price of the NAT hour, and none of them is proven for EMR 7.14.0 in this VPC. The NAT is the cheaper known-good option. NAT does not restrict destinations; the security groups allow only 443 egress and the cluster lives minutes.

## Steps as Terraform steps (trade-offs)

Chosen: declare the two steps in `aws_emr_cluster` (`step` blocks).

- For: the cluster is fully declarative, the step arguments are in the reviewed plan, no separate submit script has to be trusted, and `TERMINATE_CLUSTER` plus `keep_job_flow_alive_when_no_steps = false` give a clean end with no operator action.
- Against: the plan checksum then covers a cluster that starts working at once, so there is no pause between "cluster ready" and "job starts" for the owner to inspect. Changing a step later forces a replacement of the cluster (the provider treats `step` as immutable). After the run the cluster is gone from AWS, so a plain `terraform plan` or `apply` would plan a NEW cluster: **after the run use only the destroy path below.**
- Not chosen: the reviewed owner script `/home/namkhanh/work/o33-prep/workload/run_real_pipeline.sh`. It needs the O-line scheduler records, a stop armed by an EventBridge schedule and a created-cluster record, all of which depend on the denied capability. It remains usable for read-only evidence afterwards, but `scripts/emr-demo-evidence.sh` covers the demo's evidence.

## IAM

The EC2 role gets one inline policy (the O-line's `b2-attempt-s3` was removed at O32 retirement and is not touched):

- `s3:ListBucket` only under the pinned jar prefix, `runs/ohio-o1-20261121-01/inputs`, and `runs/ohio-o3-20261123-01` (+ `/*`), the same list the O-line policy `b2-attempt-s3` used; `GetBucketLocation`, `ListBucketMultipartUploads` on the bucket.
- Read (`GetObject`, `GetObjectVersion`): the pinned jar object, `runs/ohio-o1-20261121-01/inputs/*`, the J11 localizer object, the clock bootstrap object.
- Mutate (`Get/Put/DeleteObject`, multipart abort and list) ONLY under this run: `working/outputs/<demo_run_id>/*` and `checkpoints/<demo_run_id>/*` of the namespace. Not the rest of `working/*` or `checkpoints/*`.
- `working/emr-logs/<demo_run_id>/*` (the cluster `log_uri`): `PutObject`, multipart abort and list only. No read, no delete, as in the O-line.
- One extra write the pinned localizer requires: create-only `PutObject` of `runs/ohio-o3-20261123-01/receipts/j11-localization/i-*.json` (condition `s3:if-none-match` present, same as the O-line `CreateOnlyJ11LocalizationHostReceipts`), plus read-back of the same.
- Explicit `Deny s3:*` on `runs/*/working/watchdog/*`: every O-line watchdog evidence prefix, including the exclusive `sweep-owner.json` claims the O-line denied its cluster (`DenyClusterAccessToExclusiveWatchdogClaim`, the o3 claim among them). The narrowed Allow already excludes them; the Deny keeps that true if another policy on the role ever allowed more, and it also covers future O-line namespaces.
- No wildcard resource other than that Deny, no `iam:`, `kms:`, Bedrock, Neptune, DynamoDB, Lambda or Scheduler action.

Written paths, derived from the root: log_uri `working/emr-logs/<id>/`; Spark `--out` `working/outputs/<id>/{graph,r4}` (magic committer `__magic/` and `_$folder$` markers stay inside those prefixes); `--checkpoint-dir` `checkpoints/<id>/graph`; the J11 localizer writes only the receipt (and reads the pinned inventory under `inputs/`); the bootstrap and YARN/Spark staging use the local disk and HDFS. An unexpected write fails closed with `AccessDenied`, the step fails and `TERMINATE_CLUSTER` ends the run; the fix is a reviewed policy diff, not a wider guess.

**Not-yet-existing keys and `s3:ListBucket` (OWNER ACCEPTANCE ITEM, not applied mitigation).** `s3:ListBucket` is allowed only when `s3:prefix` matches the conditioned list above. A HEAD or exists call on ANY key that does not exist yet (ancestors of a path, and also the `--out` and `--checkpoint-dir` paths the job may probe before writing) carries no `s3:prefix` context, so S3 may answer 403 instead of 404 for it. This is the same shape as the O-line policy and has never been exercised on this workload. Consequence: the first graph step may fail at its first output check (`AccessDenied` in the step log), `TERMINATE_CLUSTER` ends the run, and the cost is about 0.5 USD plus NAT time. The owner must accept this explicitly before apply. Ancestors above `runs/<ns>` (`runs/`, the bucket root) are not in the list condition and are NOT added, because that would let the nodes list every namespace.

Optional mitigation, a HUMAN SECURITY DECISION, NOT APPLIED here: in `iam.tf` change the ListBucket condition `test = "StringLike"` to `test = "StringLikeIfExists"`. It also permits prefix-less list calls on the bucket, which widens listing to every namespace; the Deny statements and the object-level Allow are unchanged.

## Output prefixes (a deviation to review)

The order asks for outputs confined to `runs/<demo-run>/working/*` and `checkpoints/*`. The bucket policy (managed by the O-line root, not changed here) carries `DenyEveryOtherDeleteByB2Roles`: the EC2 role may delete only under `working/*` and `checkpoints/*` of the namespaces `ohio-o1-20261121-01`, `ohio-o2-20261122-01`, `ohio-o3-20261123-01`. The S3A and EMRFS committers delete during cleanup, so a brand-new `runs/ohio-demo-.../` namespace would hit that explicit Deny. The same policy also denies deletes under that namespace's `inputs/`, `outputs/`, `spark-events/`, `emr-logs/`, `control/` and `receipts/`, which is why the demo's logs go under `working/emr-logs/`, not `emr-logs/`.

Therefore the namespace is a **constant** in `locals.tf` (`ohio-o3-20261123-01`: the namespace the pinned bootstrap args and the existing J11 receipts already use), not a variable. Fresh data per apply comes from the separate variable **`demo_run_id`** (regex `^[a-z0-9-]{8,40}$`, no leading or trailing hyphen):

```text
s3://<bucket>/runs/ohio-o3-20261123-01/working/outputs/<demo_run_id>/{graph,r4}
s3://<bucket>/runs/ohio-o3-20261123-01/checkpoints/<demo_run_id>/graph
s3://<bucket>/runs/ohio-o3-20261123-01/working/emr-logs/<demo_run_id>/
s3://<bucket>/runs/ohio-o3-20261123-01/receipts/j11-localization/i-<instance>.json   (create-only, shared)
```

**Every apply needs a fresh `demo_run_id`.** It also seeds the cluster name, the tag, the policy name and the graph run id (`run-<md5>`), so a reused value collides with the earlier apply's outputs (and, with the checkpoint dir already populated, can resume or mix state). `scripts/emr-demo-preflight.sh` refuses a run id whose prefixes are non-empty or whose cluster name already exists.

The alternative, a new namespace, needs a bucket-policy change in the O-line root. That is a security change needing its own review and human approval, so it was not done here.

Spark's event log is disabled (`spark.eventLog.enabled=false`) because Spark fails to start when `spark.eventLog.dir` does not exist and an empty S3 prefix does not exist. Nothing in the evidence needs it.

## State

Local state in this directory (`terraform.tfstate`, git-ignored). There is no remote backend: a single short run does not justify an S3 backend and its bootstrap. The state file is the only handle the destroy uses to find the NAT, EIP and routes. Do not delete it. If it is lost, find the leftovers with the read-only calls below first.

### State loss: read-only discovery

Set `RID=<demo_run_id>`, profile and Region as in "Owner commands". Nothing below changes anything.

Taggable resources (tag `scholarchain:demo-run-id`):

```text
aws emr list-clusters --active --query "Clusters[?Name=='scholarchain-demo-$RID'].[Id,Status.State]" --output text
aws ec2 describe-nat-gateways --filter Name=tag:scholarchain:demo-run-id,Values=$RID --query "NatGateways[].[NatGatewayId,State]" --output text
aws ec2 describe-addresses --filters Name=tag:scholarchain:demo-run-id,Values=$RID --query "Addresses[].[AllocationId,PublicIp,AssociationId]" --output text
aws ec2 describe-internet-gateways --filters Name=tag:scholarchain:demo-run-id,Values=$RID --query "InternetGateways[].[InternetGatewayId,Attachments[0].VpcId]" --output text
aws ec2 describe-subnets --filters Name=tag:scholarchain:demo-run-id,Values=$RID --query "Subnets[].SubnetId" --output text
aws ec2 describe-route-tables --filters Name=tag:scholarchain:demo-run-id,Values=$RID --query "RouteTables[].RouteTableId" --output text
```

NOT taggable, so the tag cannot find them. Find them through their parents:

| Resource | Read-only command | What identifies it |
|---|---|---|
| `aws_route.private_default_via_nat` (on the existing private route table) | `aws ec2 describe-route-tables --filters Name=association.subnet-id,Values=<private_subnet_id> --query "RouteTables[].[RouteTableId,Routes[?DestinationCidrBlock=='0.0.0.0/0']]"` | a `0.0.0.0/0` route whose `NatGatewayId` is the NAT from the list above |
| `aws_route.egress_default_via_igw` (in the demo route table) | `aws ec2 describe-route-tables --filters Name=tag:scholarchain:demo-run-id,Values=$RID --query "RouteTables[].Routes"` | a `0.0.0.0/0` route to the demo internet gateway (it disappears with its route table) |
| `aws_route_table_association.egress` | `aws ec2 describe-route-tables --filters Name=tag:scholarchain:demo-run-id,Values=$RID --query "RouteTables[].Associations[].[RouteTableAssociationId,SubnetId]"` | the association of the demo route table to the demo subnet |
| `aws_iam_role_policy.ec2_demo` | `aws iam list-role-policies --role-name scholarchain-b2-emr-ec2`, then `aws iam get-role-policy --role-name scholarchain-b2-emr-ec2 --policy-name b2-demo-single-$RID` | the inline policy named `b2-demo-single-<demo_run_id>` |

The private route table's `0.0.0.0/0` route matters most for cost and routing: a NAT left routed keeps billing. Deleting any of these by hand is a separate owner action outside this root; list first, then decide.

## Owner commands (the owner types apply and destroy; nothing here runs them)

Always from `infra/emr-b2/demo-single` with the profile and Region set. Step list with the clock:

1. **Fresh run id.** Pick a `demo_run_id` never used before (it must not repeat from an earlier apply), e.g. `ohio-demo-20261126-02`. Edit `demo.auto.tfvars`.
2. **Login with room.** The session must outlast apply (up to 60 min), the evidence run and the destroy: at least 120 minutes. Note its expiry.
3. **Plan and checksum** (no clock yet).
4. **Preflight** (read-only, seconds): `scripts/emr-demo-preflight.sh --demo-run-id <id> --login-expires-utc <expiry>`. Do not apply unless it prints `PREFLIGHT OK`. It checks the account and Region, that the three output prefixes of the run id are empty (a list error counts as failure, never as empty), that no cluster of that name exists in any state EMR still lists, and the login lifetime.
5. **Human gate** on the checksum, the 10-resource list and the cost bounds.
6. **T0: the apply command below.** Write down T0 and the hard deadline `T0 + 60 min`. Apply blocks until the cluster is up. Keep a second terminal with the by-name stop recipe ready.
7. **T0 + 25..40 min typical:** cluster `TERMINATED`. **T0 + 60 min:** if the cluster is not `TERMINATED`, type the stop (by id from the outputs, or by name).
8. **Evidence** (read-only) once `TERMINATED`.
9. **Destroy** right after the evidence, because the NAT and EIP bill until then.

```text
export AWS_PROFILE=scholarchain-ohio AWS_REGION=us-east-2
aws sts get-caller-identity
terraform init -input=false
terraform fmt -check
terraform validate
cp variables.tfvars.example demo.auto.tfvars    # set a FRESH demo_run_id; check the ids
terraform plan -input=false -var-file=demo.auto.tfvars -out=demo.tfplan | tee plan.out.txt
terraform show -no-color demo.tfplan > plan.show.txt
sha256sum demo.tfplan                            # the checksum the human gate verifies
cd <repo root> && scripts/emr-demo-preflight.sh --demo-run-id <demo_run_id> --login-expires-utc <ISO UTC expiry>
```

Gate (docs/agents.md): a human verifies the plan checksum, account `123456789012`, Region `us-east-2`, the cost bounds above, and the create/replace list (expected: 10 to add, 0 to change, 0 to destroy). Then:

```text
terraform apply demo.tfplan                      # T0: starts the 60 minute clock; blocks until the cluster is up
```

Watch (read-only):

```text
aws emr describe-cluster --cluster-id <cluster_id> --query Cluster.Status.State
aws emr list-steps --cluster-id <cluster_id> --query 'Steps[].[Name,Status.State]' --output table
```

Evidence, after the cluster is `TERMINATED` (read-only; prints `DEMO PROVEN` only on observed success; writes `EVIDENCE.json` with status `PROVEN`, `NOT_PROVEN` or `FAILED` in every case, so an AWS error leaves a FAILED record and a nonzero exit). Default evidence root: `infra/emr-b2/demo-single/evidence/` (git-ignored); `--evidence-root` or `SCHOLARCHAIN_EVIDENCE_ROOT` overrides it:

```text
cd <repo root>
scripts/emr-demo-evidence.sh --cluster-id <cluster_id> --demo-run-id <demo_run_id>
```

It requires: cluster named and tagged for the run id and in state `TERMINATED` (not `RUNNING`, not `TERMINATED_WITH_ERRORS`); exactly the two steps `demo-collab-graph` and `demo-r4-verifier`, both `COMPLETED` with `TERMINATE_CLUSTER`, with command lines equal to the pinned jar, export, J11 run, window, policy, seed, expected graph run id `run-<md5("scholarchain-demo-graph:<id>")>` and output prefixes; graph manifest `COMPLETE` and mentioning that run id, with `run=<that id>` the only graph run directory; R4 summary `PASS`. The field names inside the manifest and summary are taken from the O-line runner, not observed. The pins in the script mirror `locals.tf`; a drift fails closed.

Teardown, right after the evidence is stored:

```text
cd infra/emr-b2/demo-single
terraform plan -destroy -input=false -var-file=demo.auto.tfvars -out=demo-destroy.tfplan | tee destroy.out.txt
sha256sum demo-destroy.tfplan                    # human verifies the destroy list
terraform apply demo-destroy.tfplan
```

Expected destroy: 10 to destroy if the cluster is still known, or 9 if the provider has already dropped the terminated cluster at refresh. The destroy removes the EMR cluster (terminating it if still alive), the NAT, EIP, routes, subnet, IGW and the inline policy. The S3 outputs, the bucket, the VPC, the roles and the existing network are left exactly as they were. Confirm in read-only calls that the NAT gateway state is `deleted` and the EIP is released.

## Which actions the first apply exercises (SCP risk is untested)

The SCP is known to deny `scheduler:CreateSchedule`. Whether it also denies anything below for this principal is untested here, and the first apply is the test. A denied action fails that resource and stops the apply; nothing is retried or worked around, and the owner decides next.

- EC2: `CreateInternetGateway`, `AttachInternetGateway`, `CreateSubnet`, `CreateRouteTable`, `AssociateRouteTable`, `CreateRoute`, `AllocateAddress`, `CreateNatGateway`, `CreateTags`, and the `Describe*` reads. On destroy: `DeleteNatGateway`, `ReleaseAddress`, `DeleteRoute`, `DisassociateRouteTable`, `DeleteRouteTable`, `DeleteSubnet`, `DetachInternetGateway`, `DeleteInternetGateway`.
- IAM: `PutRolePolicy` and `DeleteRolePolicy` on `scholarchain-b2-emr-ec2`; reads `GetRole`, `GetInstanceProfile`, `GetRolePolicy`, `ListRolePolicies`. `PassRole` of both roles is exercised by EMR itself at cluster creation.
- EMR: `RunJobFlow` (with tags, steps, bootstrap action, auto-termination policy), `DescribeCluster`, `ListInstanceGroups`, `ListBootstrapActions`, `GetAutoTerminationPolicy`, `TerminateJobFlows` on destroy.
- Not exercised: Scheduler, Lambda, SNS, Bedrock, CloudFormation.

The O-line already created every EC2 and IAM and EMR resource type above (the O32 cluster reached WAITING), which lowers but does not remove the risk for this principal and tag set. Other open risks:

- The J11 bootstrap and the Spark steps have never run end to end on this root. The O32 cluster reached WAITING but its workload never ran, so a step failure is possible and would end the cluster by design.
- IAM inline-policy propagation is eventual. EC2 launch takes minutes, which should cover it. A bootstrap `AccessDenied` shows as `TERMINATED_WITH_ERRORS` and the apply reports it.
- Not-yet-existing keys and `s3:ListBucket` (owner-acceptance item, see "IAM"): the list is conditioned on `s3:prefix`, so a HEAD/exists call on any missing key (ancestors, and the `--out` and `--checkpoint-dir` paths probed before writing) has no prefix context and S3 may return 403 instead of 404. Same shape as the O-line policy, never exercised. The first graph step may fail at its first output check, `TERMINATE_CLUSTER` ends the run, cost about 0.5 USD plus NAT time. The `StringLikeIfExists` mitigation is a human security decision and is NOT applied.
- The write set is narrower than the O-line's `working/*`. An unexpected write (for example a Spark temp directory outside the three prefixes) fails with `AccessDenied` and ends the run. That is intended; widen only by a reviewed diff.
- A permissions boundary or other organization guardrail on the existing roles is not visible from here.
- The pinned values (object versions, shas, java and aws paths) are copied from the O32 CloudFormation parameters in the retirement mirror. The objects were not re-read from S3 by this agent (see PLAN-REVIEW-BRIEF, "Verification gaps").

## Run 1 failure and fix
- Run `ohio-demo-20261127-01`, cluster `j-04841821BRF6WHA8LPJU`: step `demo-collab-graph` failed after 60 s. The AM container stderr ends with `refused MAPPING_SOURCE_REFUSED: FILE_NAME_ENCODING_UNSUPPORTED: sun.jnu.encoding is ANSI_X3.4-1968, not UTF-8; nothing was read` (check: `ResolutionNio.fileNameEncoding` reads `System.getProperty("sun.jnu.encoding")`).
- Cause: the AM `launch_container.sh` exports no LANG or LC_*, so the cluster-mode driver started in the POSIX locale.
- Fix: both steps now run `timeout -k 30 N env LC_ALL=C.UTF-8 LANG=C.UTF-8 spark-submit ... --conf spark.yarn.appMasterEnv.{LC_ALL,LANG}=C.UTF-8 --conf spark.executorEnv.{LC_ALL,LANG}=C.UTF-8`. Timeouts, TERMINATE_CLUSTER, pinned job args and the 10-resource shape are unchanged. The evidence script's pinned-args lists include the new prefix.
- UNVERIFIED: no log shows `locale -a` on the EMR 7.14 AL2023 node. C.UTF-8 is expected from glibc 2.34+, but if the JVM still reports ANSI_X3.4-1968, the fallback is `en_US.UTF-8` (may need the langpack installed).
- Run 2 used `ohio-demo-20261127-02`; see the next section.

## Run 2 failure and fix
- Observed: run `ohio-demo-20261127-02` passed the locale fix, then Spark failed with a join-ambiguity `INTERNAL_ERROR` at `GraphAlgorithms.bridges` on EMR 7.14.0.
- Fix: commit `2b6bb2b` in the submission clone. New jar sha256 `04f1824430daba2a8ca71f7800f41a12c777e590a96054b96c706a54bbfa82f3`, 5226936 bytes (the old jar `88bd0e4b...` was 5225645 bytes; its directory name was its own sha256, verified).
- Pins swapped (replace, not add): `locals.tf` `jar_sha256`, hence the IAM read resources, the `s3:prefix` ListBucket condition and both spark-submit URIs, plus `JAR_SHA` in `scripts/emr-demo-evidence.sh`. The old jar is no longer readable by the EC2 role policy.
- UNVERIFIED: the new jar must be uploaded by the owner first; byte-reproducibility of the build was not checked.
- Next run id: `ohio-demo-20261127-03`.

## Optional Hadoop MapReduce step (off by default)

**Scope, stated plainly.** This adds the project's seven Hadoop runners (J01 extract, J07 team and J08 pairs, source normalize, identifier, candidate, decision, resolution, graph export) as ONE EMR step that runs them as plain JVM processes on the **primary node** in Hadoop's **LocalJobRunner** mode. It is local-mode MapReduce on an EMR node. It is **not** YARN-distributed MapReduce: the Hadoop code is hard-wired to `mapreduce.framework.name=local` on `file:///` (`JobSupport.scala`, `LocalJobConfig.forRun`; `JOBS.md` "Local mode only"), and the other nodes do nothing for this step. Say "local-runner-on-emr-master" when you describe it; `EVIDENCE.json` carries that string in `hadoopMode`.

**Default behavior is unchanged.** `enable_hadoop_step = false` (default) makes the new `dynamic` blocks empty: the plan is the same 10 resources, the same two Spark step commands, the same IAM policy JSON (the ListBucket condition list is `concat(<the five old values>, [])`). The only visible addition is the root output `hadoop_step_command`, null when off. This was checked by `terraform fmt`, `validate` and `terraform console` on a scratch copy; no plan was run for this change.

**Enable.** In `demo.auto.tfvars` set `enable_hadoop_step = true` and the pins `scripts/emr-hadoop-upload.sh` prints: `hadoop_base_commit` (40 hex), `hadoop_script_sha256`, `hadoop_jar_sha256`, `hadoop_tests_jar_sha256`, `hadoop_inputs_sha256` (six keys), and optionally `hadoop_step_timeout_seconds` (default 1800, range 120..1800; seven stages at up to 300 s each). Variable validation refuses `true` without all of them. The step `demo-hadoop-chain` is placed before `demo-collab-graph`, `ActionOnFailure=TERMINATE_CLUSTER`, command `bash -c "timeout -s TERM -k 30 N env LC_ALL=C.UTF-8 LANG=C.UTF-8 bash -c '<fetch script, verify sha256, exec it>'"`. A Hadoop failure ends the cluster before Spark runs. The Spark steps do not read Hadoop's outputs.

**Why two jars.** The seven `Local*Runner` mains and their supervisor are test sources (`modules/hadoop/src/test`), so `hadoop/assembly` does not contain them. The owner builds two artifacts on JDK 17: `sbt hadoop/assembly` and `sbt hadoop/Test/packageBin` (uploaded as `hadoop-tests-0.1.0-SNAPSHOT.jar`). The runners find "the repository" from their own jar location (a `build.sbt` above it) and accept run roots only under `<that>/modules/hadoop/target`, so `scripts/emr-hadoop-chain.sh` lays out `WORK/build.sbt` (empty marker), `WORK/lib/*.jar` and `WORK/modules/hadoop/target/chain/`.

**Owner steps (nothing here runs them).**
1. Build both jars on JDK 17 from the commit you will name in `hadoop_base_commit`.
2. `scripts/emr-hadoop-upload.sh --assembly-jar <assembly.jar> --tests-jar <tests.jar>` prints nine `aws s3api put-object ... --if-none-match '*' --checksum-algorithm SHA256` commands (script, two jars, DBLP sample, OpenAlex sample, `demo-a.conf`, `decision-local-profile-v1.conf`, `match-scoring-v1.md`, `researcher-resolution-v1.md`) and the matching tfvars lines. Type the nine commands yourself. Re-run the printer if `scripts/emr-hadoop-chain.sh` changes: its sha is a pin.
3. Add the tfvars, then the usual flow (preflight, plan, human review, owner-typed apply).
4. After the run: `terraform output -raw hadoop_step_command > hadoop-cmd.txt`, then `scripts/emr-demo-evidence.sh --cluster-id J --demo-run-id ID --expect-hadoop --hadoop-command-file hadoop-cmd.txt`.

**IAM additions (only when enabled).** One `s3:GetObject` statement on the nine exact keys `artifacts/<sha256>/<fixed name>` (no wildcard, no version action), and nine `artifacts/<sha256>/*` entries in the ListBucket prefix condition. No new write: the step uploads to `outputs/<run>/hadoop/...`, which `MutateThisRunOutputsAndCheckpointsOnly` already grants (it covers the whole `outputs/<run>/` prefix; narrowing it would change the default policy, so it was left alone).

**Gates for `PROVEN` with `--expect-hadoop`.** Exactly three named steps, the Hadoop one ended before Spark started, COMPLETED, `TERMINATE_CLUSTER`, Args equal to the Terraform output; `chain-summary.json` status OK; a completion file under the deterministic run id for each of the seven runners; each runner's stdout has `outcome=SUCCEEDED` and its `*.run.completion=COMMITTED` line; `MAP_INPUT_RECORDS > 0` in the J01 and graph-export stdout. The local run of the same inputs showed 10 (DblpExtractJob) and 83 (GraphCandidateExportJob); the check requires only a positive value.

**Unverified (first apply tests them).**
- EMR 7.14.0's Hadoop version against the 3.4.2 the code compiles with. Not read from the logs.
- `/usr/lib/jvm/jre-17/bin/java`: seen as the step runner's `java` and as `JAVA_HOME` of the Spark containers in the run `ohio-demo-20261127-03` logs; not seen executing this code. The script refuses anything but `java.specification.version = 17` and `sun.jnu.encoding = UTF-8`.
- Class path order: assembly first, tests jar second, `hadoop classpath --glob` third, with `/etc/hadoop/conf` removed (reason in the script header). If a class conflict appears, the first suspect is a library the assembly bundles that the node also ships.
- The tests jar is assumed to need nothing from the test class path beyond the assembly and Hadoop (the runner sources import only the JDK and `scholarchain.domain`); a hidden ScalaTest dependency would show as `NoClassDefFoundError` in `stdout/<stage>.err`.
- `/mnt/var/lib/hadoop/steps/<id>` as the working directory (writable by `hadoop`); the script falls back to `/mnt/var/tmp`, then `/tmp`.
- `aws s3 cp` from the node into `outputs/<run>/hadoop/` under the bucket policy (no deny on that prefix was found by reading the policy).
- Live bucket policy, read-only `aws s3api get-bucket-policy` on 2026-11-26: the put-like Deny statements are `DenyInsecureTransport` (only when not TLS), `RequireIfNoneMatchForJ11ProtectedAndHostReceiptCreation` (4 specific artifacts keys, J11 bootstrap shas) and `RequireConditionalCreateForOhioBootstrapObject` (3 specific clock-bootstrap keys). None matches a new `artifacts/<sha>/` key. It is a point-in-time read, not a guarantee against later edits or SCPs; an earlier owner put of the new Spark jar to a brand-new `artifacts/<sha>/` key with AccountFullAccessRole succeeded, so such keys are creatable.
- Node-side region: the script exports `AWS_DEFAULT_REGION=us-east-2` and passes `--region` on every aws call; the Terraform string does the same for its one `aws s3 cp`. Unverified on a node.
- TERM handling: `timeout -s TERM` reaches the exec'd script, which traps TERM, stops its child and exits 143 so the `failed/` upload runs; tested with a mock only. The 30 s kill grace may cut a large upload.
- The whole chain was never run end to end on this branch; only `bash -n`, argument checks and a fixture test of the verdict code.
