# Plan review brief: demo-nonat (NAT-less EMR demo), revision 2, for `code-reviewer`

Work order WO-NONAT-01, revision 2 after the REQUEST_CHANGES review (findings F1 to F8). Read-only review. Nothing here was applied; do not apply and do not run anything that mutates AWS. See also `README.md` in this directory (stop design, mandatory owner watcher, owner commands).

## Intent

`infra/emr-b2/demo-single` is proven (run 03) but needs a NAT gateway, and the organization SCP `p-udj9vpmu` now explicitly denies `ec2:CreateNatGateway`. That is an access-control decision and this root does not route around it: no NAT gateway, NAT instance, proxy host, internet gateway, public subnet, EIP or default route. The only direction taken is a private subnet with no internet path that reaches AWS through VPC endpoints (the pre-existing S3 gateway endpoint plus interface endpoints created here). The Spark graph and R4 steps, jar sha `04f18244...`, pinned inputs, `C.UTF-8` env and stop design are those of demo-single: the step command lines in the plan are unchanged.

Differences from demo-single, complete list:
- `locals.tf`: `hadoop.tf` is an identical copy; `locals.tf` differs ONLY in the cluster configuration, new in rev 2 (F1): `core-site` `fs.s3a.endpoint.region = us-east-2` and `spark-defaults` `spark.yarn.appMasterEnv.{AWS_REGION,AWS_DEFAULT_REGION}` and `spark.executorEnv.{AWS_REGION,AWS_DEFAULT_REGION}` = `us-east-2`. They are cluster configuration, not step text, so the pinned step commands are unchanged. **Cluster configuration is not pinned by `scripts/emr-demo-evidence.sh`** (only step command lines are), so a drift there would not fail the evidence check. I did not add an EMRFS-specific key: I do not know one that is documented.
- `iam.tf`: only the inline policy name (`b2-demo-nonat-<run id>`); the policy document is identical.
- `cluster.tf`: `depends_on` (endpoints, endpoint SG rules, inline policy), two extra preconditions, header comment.
- `data.tf`, `endpoints.tf`, `outputs.tf`, `variables.tf`, `providers.tf` (tag value), `README.md`: new or adapted.
- Scripts: `--root demo-single|demo-nonat` on both (default demo-single, behavior unchanged, checks 1 to 7 only).

## What is created (plan observed: 10 to add, 0 to change, 0 to destroy)

1. `aws_security_group.endpoints` (`scholarchain-demo-<run>-vpce`, no inline rules, so no egress)
2. `aws_vpc_security_group_ingress_rule.endpoints_from_primary` (tcp 443 from `sg-01464083465ac89d1`)
3. `aws_vpc_security_group_ingress_rule.endpoints_from_core` (tcp 443 from `sg-03d110dfaa6f19b0f`)
4. to 8. `aws_vpc_endpoint.interface["elasticmapreduce"]`, `["sts"]`, `["ec2"]`, `["monitoring"]`, `["logs"]`
9. `aws_iam_role_policy.ec2_demo` (inline policy on the existing role `scholarchain-b2-emr-ec2`)
10. `aws_emr_cluster.demo`

All five endpoints: Interface type, `private_dns_enabled = true`, single subnet `subnet-07e8b3d0d1a879087` (us-east-2a), the new endpoint SG, ipv4.
**Endpoint policies (F4): the AWS default (full access) on all five, for the first attempt** (plan shows `policy = null`). The `aws:PrincipalAccount` policies of revision 1 were removed: a restrictive policy could itself be the reason a node call fails, and the first attempt should show only whether the network path works. Access is limited by the endpoint security group (443 from the two cluster groups only) and by IAM. Tightening is a later, separate change.
Not present, as required: NAT gateway, EIP, internet gateway, extra subnet, route table, route, route table association. The existing S3 gateway endpoint `vpce-075abc7422f02742f` and the three security groups are read through data sources only. The service-access SG gets no change.

Plan file (local, git-ignored): `infra/emr-b2/demo-nonat/demo.tfplan`, **SHA-256 `b5b0c98bb1e21a861a440518846cb39d156fa0e736538a5a5c8d978e0aae506f`** (revision 2; revision 1 was `16d9aeca...` and is superseded), `demo_run_id = ohio-demo-20261127-05`, `enable_hadoop_step = false`. `terraform fmt -check` and `terraform validate` pass. Observed at plan time: both cluster groups have an egress rule allowing tcp 443 to `0.0.0.0/0`; the private route table `rtb-0db5f1d232fa6c057` has no default-style route (the new precondition passed); the S3 gateway endpoint policy is full access. A rev 2 plan with `enable_hadoop_step=true` (scratch file, not a gate) also showed 10 to add.

## Default-style route guard (F3)

`aws_emr_cluster.demo` has a `lifecycle.precondition` that fails the plan if the private subnet's route table has a route to `0.0.0.0/0`, `0.0.0.0/1`, `128.0.0.0/1`, `::/0`, `::/1` or `8000::/1` (IPv4 and IPv6 defaults and the two halves that together equal one). It replaces the earlier warning-only check, and a second precondition ties the S3 gateway endpoint to this route table. The same route test is in preflight check 8a. For `--root demo-nonat` the evidence script saves `private-route-table.json` (describe-route-tables for the private subnet) and `vpc-endpoints.json` (describe-vpc-endpoints for the VPC) into the evidence directory and fails if a default-style route is present. Limits: it tests the route table associated with the subnet at plan or preflight time, not later changes, and not other egress paths (a second ENI with a public IP does not exist in this design, but is not tested).

## Preflight for demo-nonat (F2, F8): scripts/emr-demo-preflight.sh --root demo-nonat

All read-only describe calls; any AWS or parse error is a FAIL: 8a route guard (above); 8b the subnet is in the VPC and its AZ is printed; 8c no existing interface endpoint with private DNS for any of the five services in the VPC; 8d `describe-vpc-endpoint-services` shows all five offered in the subnet's AZ; 8e the VPC DHCP options have no custom `domain-name-servers` (AmazonProvidedDNS or unset); 8f information only, network interface counts by type and description so the operator sees the other tenants of the VPC. Tested ONLY against the synthetic stub `scripts/tests/emr-demo-aws-stub/aws` (scenarios: all good, IPv6 default route, clashing endpoint, service not offered in the AZ, custom DHCP DNS: each failed or passed as expected). The new calls were never run against real AWS. `--root demo-single` runs checks 1 to 7 exactly as before.

## VPC-wide private DNS blast radius (F2)

Private DNS on an interface endpoint overrides the public regional name (for example `sts.us-east-2.amazonaws.com`, `ec2.us-east-2.amazonaws.com`, `logs.us-east-2.amazonaws.com`) for EVERY resource in the VPC, in every subnet, not only the EMR cluster. After apply those names resolve to endpoint ENIs in one AZ, reachable only from the two EMR security groups. Any other tenant of `vpc-0ce56f5bff529ff7e` that calls these five services (including one that currently reaches them through another path) will time out until the endpoints are destroyed. The owner states the VPC contents; preflight 8f prints the ENI inventory; 8c blocks an existing endpoint with the same services. Anything in other AZs also resolves to the single-AZ ENIs (cross-AZ, still works, but is a dependency on AZ a).

## Why this endpoint list (public AWS documentation pages read with curl; the aws-docs MCP tool was not available)

- EMR "Sample policies for private subnets that access Amazon S3": for 7.0.0 and later the nodes need S3 for the AL2023 repository `al2023-repos-us-east-2-de612dc2`, the EMR repository `repo.us-east-2.emr.amazonaws.com`, and for logging the system log bucket `aws157-logs-prod-us-east-2` plus the log destination bucket. All are same-Region S3 buckets and use the existing gateway endpoint, whose policy is full access.
- EMR "Connect to Amazon EMR using an interface VPC endpoint": `com.amazonaws.<region>.elasticmapreduce` with private DNS resolves the default EMR API name to the endpoint.
- EMR "Amazon VPC options": the dedicated EMR service endpoint (`aws.api.<region>.emr-service-cell01`) is for EMR 8.0.0 and later only; this is 7.14.0, so it is not created. The same page says services without an endpoint need NAT or an internet gateway, which this root cannot have.
- `sts`: the pinned bootstrap and J11 localizer are given `--account-id` and `--region`, so they very likely call `sts get-caller-identity` on the node (not proven).
- `ec2`, `monitoring`, `logs`: precautionary, not proven needed, about 0.011 USD/h each.
- The owner's dry run covered `ec2:CreateVpcEndpoint` for six services: elasticmapreduce, sts, logs, ec2, monitoring and s3. This root creates five of them; s3 is covered by the existing gateway endpoint and no S3 interface endpoint is created. The dry run did not cover security group creation, rule authorization or tagging.
- Not created on purpose: an S3 interface endpoint, `kms`, `glue`, `secretsmanager`, `dynamodb`, `ecr`, `ssm`.

## Failure modes

1. Endpoint private DNS collision with an existing endpoint: preflight 8c fails first; if skipped, creation fails at apply.
2. An SCP or IAM deny on `ec2:CreateSecurityGroup`, `AuthorizeSecurityGroupIngress`, `CreateTags` or a `CreateVpcEndpoint` variant surfaces at apply. The cluster depends on all of them, so nothing runs; but apply may stop partway with endpoints created (billing): check and destroy.
3. A node call to a service without an endpoint hangs. Symptom: cluster stays STARTING or BOOTSTRAPPING, or a step stalls. **Idle timeout, keep-alive false and the step wrappers do not bound a hang before the cluster is RUNNING or WAITING** (the cluster is not idle and runs no step). Only the owner watcher bounds it (next section).
4. Global-name use: the S3A client or AWS SDK asking `s3.amazonaws.com` or the global STS name has no route. Partly mitigated by the F1 configuration (S3A and SDK region); whether EMRFS honors `fs.s3a.endpoint.region` is unverified, and an SDK in the J11 localizer using the global STS name would hang.
5. A restrictive endpoint policy is no longer a cause (F4).
6. IAM unchanged in scope; no extra permission for endpoints. If the applying principal lacks `ec2:CreateSecurityGroup`, `CreateVpcEndpoint` or `CreateTags`, apply fails at creation.
7. Destroy ordering: Terraform terminates the cluster, then removes the endpoints, then the security group, by dependency. If the cluster already ended, destroy only removes it from state.
8. Terraform apply can error and leave a live or tainted cluster (see watcher).

## Mandatory owner watcher and apply-error rule (F5)

T0 is the moment the owner confirms `terraform apply`. If the cluster is not RUNNING or WAITING by T0 + 20 minutes (or already TERMINATING/TERMINATED), the owner terminates it by name: `terraform output -raw fallback_owner_stop_command` prints the list-clusters command, then `aws emr terminate-clusters --cluster-ids <id> --region us-east-2`. The by-name path is the one to use because a blocked apply has returned no outputs. After ANY apply error run `aws emr list-clusters --active --region us-east-2 --profile scholarchain-ohio` and terminate any cluster named `scholarchain-demo-<run id>`, since a failed apply can leave a tainted but live cluster. How long the provider's own wait runs before apply returns on a hung cluster is not known to me (provider 6.44.0 `aws_emr_cluster` create timeout not checked). Full text in `README.md`.

## What I could NOT verify (most important first)

1. **Whether a cluster with no internet and only these endpoints reaches RUNNING and completes the steps.** No source shows an EMR 7.14.0 cluster booting with no NAT and no internet gateway. The EMR documentation does not state what a 7.x node calls beyond S3 and the EMR API. A failure on the first live attempt is a plausible outcome.
2. What else the nodes might call and I could not prove: EMR instance-controller and log-pusher destinations (documented ones are S3 buckets), the EMR API name from the node (assumed the regional `elasticmapreduce` name through the endpoint), `dnf` mirrors beyond the AL2023 S3 bucket (a redirect to a non-S3 host would hang), time sync (link-local `169.254.169.123`, expected fine), instance metadata (link-local), SSM agent (not needed), CloudWatch agent (not configured), global S3 and STS names, and whether EMRFS honors the S3A region property.
3. VPC contents and other tenants (the owner states them; preflight 8f/8c are unrun against real AWS).
4. That the live SG rules match what plan read (read live at plan time, passed; EMR adds managed rules at cluster create, not in this root).
5. Provider 6.44.0 behavior for `aws_vpc_endpoint` with no policy and private DNS, and for apply error and taint handling; planned and validated only.
6. The plan ran under the owner's current login, possibly broader than the applying principal; SCP and IAM effects at apply are untested.
7. No security scanner (tfsec, trivy, checkov) is installed; none ran. Manual scan: no secret value, no public ACL, no `Principal` in any `.tf` file now (the endpoint policy document was removed); the only `0.0.0.0/0` strings are in comments, error messages and the route guard.
8. Hadoop step: planned (10 add, rev 2), never applied.
9. Pins (jar, bootstrap, J11 versions) copied from demo-single, not re-read from the bucket.
10. Scripts: `bash -n` clean on both; preflight nonat branch and the evidence nonat part exercised only against the synthetic stub (never AWS). Running the evidence stub created two synthetic FAILED evidence directories under `infra/emr-b2/demo-nonat/evidence/` (`emr-demo-evidence-20261127T002522Z-3557670` and `-3557692`, git-ignored, fake cluster `j-ABCDEFGH12`); they are not real evidence, and I did not delete them (no cleanup by agents): the owner should remove them before a real run.
11. Both scripts now take `--root demo-single|demo-nonat` (and `--vpc-id`; the evidence script also `--subnet-id`); with the default they behave as before. Only the nonat branch runs the new calls.

## Cost estimate

- Five interface endpoints, one AZ, about 0.01 USD/h each (list price to be confirmed) is about 0.05 USD/h, plus about 0.01 USD/GB processed (small here; S3 goes through the gateway). Billed from creation until destroy, independent of the cluster.
- Cluster: 3 x m5.xlarge (EC2 about 0.192 plus EMR about 0.048 USD/h each) about 0.72 USD/h, capped by the step timeouts (graph 900 s, R4 600 s, Hadoop 1800 s if enabled) once running. A cluster stuck before RUNNING bills until the watcher stops it at T0 + 20 minutes, about 0.25 USD.
- No NAT (about 0.045 USD/h) and no EIP charge. A 30 minute successful run plus one hour of endpoint life is roughly 0.4 to 1 USD.

## Stop design and teardown

The root terminates the cluster itself after the steps; no scheduler, Lambda, EventBridge or CloudFormation. Layers: idle timeout 300 s, keep-alive false, `TERMINATE_CLUSTER` plus `timeout` on every step (observed in the plan), and the owner stop (`owner_hard_stop_command`, by name `fallback_owner_stop_command`). Layers 1 to 3 do not cover a hang before RUNNING or WAITING (the watcher does). Endpoints and the endpoint SG bill after the cluster ends until the owner destroys the root:

```
cd /home/namkhanh/ScholarChain/infra/emr-b2/demo-nonat
export AWS_PROFILE=scholarchain-ohio AWS_REGION=us-east-2
terraform destroy        # output owner_destroy_command; expected 10 destroys; human approval required
```

Keep the local state until the destroy is verified.

## Ignore lines

The repository `.gitignore` already covers `*.tfstate`, `*.tfstate.*`, `*.tfplan`, `*.tfvars` (so `demo.auto.tfvars`), `.terraform/` and `crash.log` (checked with `git check-ignore`). `infra/emr-b2/demo-nonat/.gitignore` covers `evidence/`. No change to the root `.gitignore` is required. If a single root rule is preferred: `infra/emr-b2/demo-*/evidence/`.
`variables.tfvars.example` now uses the placeholder `demo_run_id = "ohio-demo-YYYYMMDD-NN"` (F7), which fails both the variable validation and the preflight if copied blindly.

## Please check

1. No NAT, EIP, IGW, public subnet, route or other internet path in any `.tf` file (grep `aws_nat`, `aws_eip`, `aws_internet_gateway`, `aws_route`, `gateway_id`; I observed none).
2. `endpoints.tf`: SG has only the two 443 ingress rules from the cluster groups and no egress; default endpoint policies.
3. `cluster.tf` preconditions (default-style routes IPv4 and IPv6, S3 gateway endpoint on the private table); `data.tf` data sources are read only; the egress `check` warns only.
4. `locals.tf` against demo-single: only the new region properties; `iam.tf`: only the policy name.
5. Scripts: `--root` defaults preserve demo-single behavior; the nonat calls are read-only describe calls; the stub under `scripts/tests/emr-demo-aws-stub/`.
6. README references from `.tf` files and scripts now resolve (Stop design, IAM, State, Optional Hadoop MapReduce step).
