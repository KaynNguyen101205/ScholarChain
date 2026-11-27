# EMR single-run demo root, NAT-less variant (Ohio)

Independent root. Same cluster, steps, pins and stop design as `../demo-single` (read its README for the parts not repeated here), but with NO internet path: no NAT gateway, no NAT instance, no proxy, no internet gateway, no public subnet, no EIP, no default route. The organization SCP denies `ec2:CreateNatGateway`; that is an access-control decision and nothing here works around it. The private subnet reaches AWS only through the pre-existing S3 gateway endpoint and the interface endpoints created here. Nothing in this directory is applied by an agent: the owner types `terraform apply` and `terraform destroy`.

This is a FIRST ATTEMPT. No evidence exists that an EMR 7.14.0 cluster with no internet and only these endpoints reaches RUNNING and completes its steps. Read `PLAN-REVIEW-BRIEF.md` first.

## What it creates (10 resources) and what it only reads

Creates: one endpoint security group, two ingress rules (tcp 443 from the EMR primary group and from the EMR core group), five interface endpoints in the private subnet's AZ with private DNS (`elasticmapreduce`, `sts`, `ec2`, `monitoring`, `logs`; default endpoint policy, restricted only by the security group), one inline policy on the existing EC2 role (`b2-demo-nonat-<run id>`), and the EMR cluster. Reads only (data sources): VPC, subnet, private route table, the S3 gateway endpoint, the three EMR security groups and their rules, the two roles and the instance profile. Every created resource carries `scholarchain:demo-run-id` (provider default tags); the inline policy and the security group rules cannot be tagged, and are removed by the destroy.

## Network decision and blast radius

- S3 (data, Amazon Linux 2023 repo, EMR repo, EMR system log bucket) uses the existing gateway endpoint, whose policy is full access (observed at plan time).
- Private DNS on an interface endpoint changes the service's regional name (for example `sts.us-east-2.amazonaws.com`) for the WHOLE VPC, not only for this cluster: every other resource in `vpc-0ce56f5bff529ff7e`, in any subnet, resolves it to the endpoint ENIs in this one AZ, and can use them only if its security group is allowed by the endpoint security group (only the two EMR groups are). Anything else in the VPC that calls those five services will start timing out for as long as the endpoints exist, even if it was working through another path. `scripts/emr-demo-preflight.sh --root demo-nonat` prints the VPC's ENI counts so the owner sees the other tenants, and fails on an existing interface endpoint that already covers the same services with private DNS.
- Endpoints bill hourly until the owner destroys the root, even after the cluster ended.

## Stop design (in policy, and honest about what it does not bound)

Four layers, as in demo-single:
1. `auto_termination_policy.idle_timeout = 300`: EMR ends a cluster that is idle in WAITING. It does not act before the cluster is up.
2. `keep_job_flow_alive_when_no_steps = false`: the cluster ends after the last step.
3. Every step: `ActionOnFailure = TERMINATE_CLUSTER` and a `timeout` wrapper in the step command (graph 900 s, R4 600 s, Hadoop 1800 s when enabled).
4. The owner-typed stop, the control of last resort.

**Idle timeout and step wrappers do NOT bound a hang before the cluster reaches RUNNING or WAITING.** If a node cannot reach a service during boot or bootstrap (the failure this root is most likely to show), the cluster sits in STARTING or BOOTSTRAPPING: it is not idle and no step runs, so layers 1 to 3 never trigger, and instances bill. A bootstrap that fails ends the cluster with TERMINATED_WITH_ERRORS, but a call that hangs without failing may not.

### Mandatory owner watcher

The owner runs this in a second terminal when apply starts. T0 is the moment `terraform apply` is confirmed.

- At T0 + 20 minutes, if the cluster state is not RUNNING or WAITING (or already TERMINATING/TERMINATED), terminate it by name:
  ```
  export AWS_PROFILE=scholarchain-ohio AWS_REGION=us-east-2
  terraform -chdir=infra/emr-b2/demo-nonat output -raw fallback_owner_stop_command   # prints the list-clusters command
  aws emr list-clusters --active --region us-east-2 --query "Clusters[?Name=='scholarchain-demo-<run id>'].[Id,Status.State]" --output text
  aws emr terminate-clusters --cluster-ids <id printed above> --region us-east-2
  ```
  The by-name lookup is used because while a hung apply is blocked no outputs exist and the cluster id may not be known.
- Also at the 60 minute hard deadline: terminate if still alive (`owner_hard_stop_command`).
- `terraform apply` can error (a provider wait timeout, a throttle, a failed step) and leave a live or tainted cluster behind. After ANY apply error run `aws emr list-clusters --active --region us-east-2 --profile scholarchain-ohio` and terminate any cluster named `scholarchain-demo-<run id>`. Do not assume a failed apply left nothing running.
- After the watcher stop and the evidence, run the destroy below so the endpoints stop billing.

## Cost estimate

About 0.05 USD/h for five interface endpoints (one AZ, about 0.01 USD each; confirm on the pricing page) plus data processing, and about 0.72 USD/h for three m5.xlarge while the cluster is up. No NAT and no EIP charge. A 30 minute run plus one hour of endpoint life is roughly 0.4 to 1 USD; a cluster stuck for 20 minutes before the watcher stops it adds about 0.25 USD.

## IAM

The same inline-policy approach as demo-single on the existing role `scholarchain-b2-emr-ec2`: read the pinned jar, inputs and bootstrap artifacts; mutate only this run's `working/outputs/<run>/` and `checkpoints/<run>/`; append-only `working/emr-logs/<run>/`; an explicit Deny on `runs/*/working/watchdog/*`. The one extra write is the create-only J11 localization receipt (`i-<instance>.json`), which the pinned localizer always writes, guarded by `s3:if-none-match`. The policy document is identical to demo-single's except for the policy name. No extra permission is needed for the endpoints (they are network objects). The principal that applies this root needs ec2 permissions to create a security group, security group rules, VPC endpoints and tags; the SCP allowed `ec2:CreateVpcEndpoint` in the owner's dry run, the others were not dry-run.

## State

Local state, no backend, never committed (`*.tfstate*` is git-ignored). The state file is the only handle the destroy uses to find the endpoints and the security group, so keep it until the destroy is verified. If state is lost, find the resources by tag `scholarchain:demo-run-id = <run id>` (endpoints and the security group; the security group is named `scholarchain-demo-<run id>-vpce`) and the cluster by name, with read-only describe calls, and hand the list to the owner.

## Cluster configuration differences from demo-single (the only ones)

In `locals.tf`: `fs.s3a.endpoint.region = us-east-2` in `core-site`, and `AWS_REGION` / `AWS_DEFAULT_REGION` for the YARN AM and executors in `spark-defaults` (`spark.yarn.appMasterEnv.*`, `spark.executorEnv.*`). They keep the S3A and AWS SDK clients on the regional endpoints, because the global `s3.amazonaws.com` name has no route here. They are cluster configuration, not step text, so the step command lines are unchanged. `scripts/emr-demo-evidence.sh` pins the step command lines only; it does NOT pin cluster configuration. Whether EMRFS (`s3://` paths) honors the S3A property is unverified.

## Owner commands (the owner types apply and destroy; nothing here runs them)

```
cd /home/namkhanh/ScholarChain
export AWS_PROFILE=scholarchain-ohio AWS_REGION=us-east-2
cp infra/emr-b2/demo-nonat/variables.tfvars.example infra/emr-b2/demo-nonat/demo.auto.tfvars   # then set a real demo_run_id; the placeholder fails validation
scripts/emr-demo-preflight.sh --root demo-nonat --demo-run-id <run id> --login-expires-utc <ISO UTC> --tfvars infra/emr-b2/demo-nonat/demo.auto.tfvars
cd infra/emr-b2/demo-nonat && terraform init && terraform plan -out=demo.tfplan && sha256sum demo.tfplan
# a human verifies the checksum, account, Region, cost and the list of 10 additions, then:
terraform apply demo.tfplan          # start the watcher above at the same moment
cd ../../.. && scripts/emr-demo-evidence.sh --root demo-nonat --cluster-id <id> --demo-run-id <run id>
terraform -chdir=infra/emr-b2/demo-nonat destroy    # expected 10 destroys; ends endpoint billing
```

The evidence script with `--root demo-nonat` also saves the private subnet's route table and the VPC's endpoint list into the evidence directory and fails if a default-style route exists.

## Optional Hadoop MapReduce step (off by default)

`enable_hadoop_step` (default false) adds one step, `demo-hadoop-chain`, before the Spark steps: the seven `Local*Runner` mains as plain JVMs in LocalJobRunner on the EMR primary node, not YARN. `hadoop.tf` is identical to demo-single's. It needs the nine pinned objects uploaded first (`scripts/emr-hadoop-upload.sh` prints the commands; it never runs them), the six `hadoop_*` variables, and adds read-only IAM for those objects. It only needs S3 on the node (`aws s3 cp`), so it adds no endpoint need. With the flag off the plan is the one in this repository; with it on the plan still has 10 resources. Pass `--expect-hadoop --hadoop-command-file FILE` to the evidence script (`terraform output -raw hadoop_step_command > FILE`). Its own unverified items are listed in demo-single's `PLAN-REVIEW-BRIEF.md` and `README.md`, and still hold.
