# infra/emr-b2: independent EMR B2 root (local candidate)

Work order: WO-P12-EMR-B2-HCL-01. Owner: `infra-engineer`.

## Status

- LOCAL CANDIDATE, UNSTAGED, NOT REVIEWED. Nothing here is approved for use.
- No Terraform command of any kind was run for this root: no `version`, `fmt`, `init`, `validate`, `plan`, `apply`, or `destroy`. No AWS, STS, or provider call was made. No `.terraform/` directory or `.terraform.lock.hcl` exists.
- The configuration uses Terraform JSON syntax (`*.tf.json`, <https://developer.hashicorp.com/terraform/language/syntax/json>). JSON parsing and `checks/static_checks.py` check structure and stated invariants only. They do **not** validate Terraform semantics, provider schemas, IAM evaluation, or AWS behavior. `terraform validate` and a reviewed plan remain later gates.
- Every create, arm, and cluster toggle defaults to `false`. The bundled preview inputs are fictional and cannot create anything (see "Readiness").
- Declared booleans, digests, and receipts in variables are declarations. They are not proof of cloud enforcement, deployed code identity, or a successful watchdog sweep. A later P13 live gate remains mandatory.

## Independence from the vector root

This root shares no state, backend key, module, data source, or file reference with `infra/terraform`. It reads no remote state, grants nothing to the existing vector roles, holds no S3 Vectors privilege, and does not modify the existing semantic-context or binding bucket policies. The B2 bucket and its single bucket policy are new and dedicated.

## Files

| File | Content |
|---|---|
| `versions.tf.json` | Terraform `~> 1.11.1`, `hashicorp/aws` `= 6.44.0`, partial S3 backend |
| `providers.tf.json` | One `aws` provider: `region`, `allowed_account_ids`, default tags. No credentials |
| `variables.tf.json` | Inputs, five phase toggles, nullable pins and receipts |
| `locals.tf.json` | Names, prefixes, readiness checks, watchdog event binding, Spark config, every IAM document as JSON |
| `network.tf.json` | VPC, two private subnets, route tables, S3 gateway endpoint, security groups and rules, temporary egress |
| `storage.tf.json` | Dedicated bucket, versioning, SSE-S3, public access block, bucket policy |
| `iam.tf.json` | Four dedicated roles, instance profile, inline policies, one managed attachment |
| `watchdog.tf.json` | SNS, log group, Lambda from a pinned package, invoke config, schedule group, arm schedule, alarms |
| `cluster.tf.json` | `aws_emr_cluster.b2`, the only cluster creation path |
| `outputs.tf.json` | `b2_infra_contract` and the unattached `b2_operator_policy_proposed_json` |
| `contract/` | Minimal versioned schema and a LOCAL_PREVIEW example contract |
| `examples/LOCAL_PREVIEW.tfvars.json` | Fictional, disabled inputs. Not a real var-file and not auto-loaded |
| `checks/static_checks.py` | Standard-library offline checker with negative mutations |
| `DOCS-REFERENCES.md` | Provider v6.44.0 docs for every resource and field used |

## Lifecycle phases

| Phase | Toggle | Resources | Plan-time prerequisites | Cost note |
|---|---|---|---|---|
| 1 Foundation and support | `enable_foundation` | VPC, private subnets A and B, private route tables, S3 gateway endpoint, primary, core, and service-access security groups and rules, bucket and its configuration, EMR service role, EC2 role and instance profile | `input_mode = APPROVED`, two distinct AZs in the Region | Bucket storage and requests only |
| 2 Temporary egress | `enable_temporary_egress` | IGW, egress subnet in the attempt AZ, EIP, zonal NAT, egress route table, private default route in the attempt AZ only | Foundation, APPROVED | NAT hourly and per-GB, EIP hourly |
| 3 Watchdog infrastructure | `enable_watchdog_infrastructure` | SNS topic, optional email subscription, log group, watchdog and scheduler roles, Lambda, event invoke config, schedule group, error and throttle alarms | Foundation, APPROVED, pinned `watchdog_artifact` in the B2 bucket | Low |
| 4 Per-attempt arm | `enable_attempt_arm` | `rate(1 minute)` schedule bound to the intent, attempt-scoped watchdog policy, missing-invocation alarm | Watchdog infrastructure, bound `attempt_intent`, `notification_confirmation`, source, JAR, and input pins | Low |
| 5 Cluster | `enable_cluster` | Attempt-scoped instance S3 policy, `aws_emr_cluster.b2` | Zero readiness blockers, acknowledgement naming the declared function version, intent deadline not passed | 3 x c4.2xlarge On-Demand plus EMR fee and EBS |

Phases are separate toggles so each can be planned and reviewed alone. The intended order is 1, 2 and 3 (either order), then 4, then 5.

## Readiness

`local.readiness_checks` maps each blocker code to a condition. `b2_infra_contract.readiness` reports `NOT_READY` with the true codes, or `DECLARATION_READY` only when none is true. The codes are `INPUT_MODE_NOT_APPROVED`, the four `*_DISABLED` phase codes, `SOURCE_PIN_MISSING`, `JAR_PIN_MISSING`, `JAR_PIN_BINDING_MISMATCH`, `INPUT_PIN_MISSING`, `INPUT_PIN_BINDING_MISMATCH`, `WATCHDOG_ARTIFACT_MISSING`, `WATCHDOG_ARTIFACT_BINDING_MISMATCH`, `ATTEMPT_INTENT_MISSING`, `ATTEMPT_INTENT_BINDING_MISMATCH`, `ATTEMPT_ACKNOWLEDGEMENT_MISSING`, `ATTEMPT_ACKNOWLEDGEMENT_BINDING_MISMATCH`, and `NOTIFICATION_CONFIRMATION_MISSING`.

- Every binding check fails closed: an unreadable or null field counts as a mismatch.
- The acknowledgement is a receipt object, not a flag. It must match the attempt, account, Region, intent key, version, and SHA-256, the watchdog package SHA-256, the schedule name, and a versioned receipt under `runs/<attemptId>/receipts/`. The cluster also requires it to name the declared published function version.
- `DECLARATION_READY` means only that the declared inputs are internally consistent. `externalGatesPending` lists what no declaration can prove, and `deploymentClaim`, `liveProtectionClaim`, and `watchdogSweepClaim` are always `NONE`.
- A plan with `enable_cluster = true` fails while any blocker remains. A plan with any phase toggle on fails in LOCAL_PREVIEW mode. The preview account `000000000000` also fails the provider's `allowed_account_ids` check against any real account.

## Watchdog boundary: agreed versus proposed

Source: `docs/agent-runs/phase-12/emr-b2-scope-01/WATCHDOG-INTERFACE-DRAFT.md`. The P13 reply is still pending.

Agreed by the owner (per that draft): independent root and separate state; private subnet and temporary egress; P12 owns HCL, IAM, and watchdog infrastructure while the vector root stays unchanged; the local candidate stays unstaged with no backend bootstrap or AWS operation.

Proposed, not agreed:

- The P12/P13 split: P12 declares infrastructure and the package interface; P13 owns the executable, intent and acknowledgement validation, UNKNOWN reconciliation, receipts, collection, and cleanup. P13 currently has audit scope only.
- `aws_emr_cluster` as the only creation path; P13 never calls RunJobFlow (the proposed operator policy denies it). An UNKNOWN create is reconciled, never retried.
- External-step mode: keep-alive, idle fallback of 300 s, explicit terminate by P13. No terminate-after-last-step claim.
- Package interface: S3 bucket, key, non-null immutable object version, base64 SHA-256 of the exact ZIP, pinned runtime and handler.
- Ordering: (1) deploy and verify the watchdog under a later approval; (2) freeze the immutable intent; (3) arm with the schedule bound to the intent locator, version, and SHA-256; (4) verify an acknowledgement bound to that intent and package; (5) persist CREATE_ATTEMPTED before the creation request; (6) reconcile any uncertain create or step outcome, where zero discovery matches stay UNKNOWN; (7) termination acknowledgement is not reclamation, so verify cluster, EC2, EBS, ENI, NAT, EIP, and support inventory before disarming.
- Event schema `scholarchain.b2.watchdog-sweep/v1-proposed` (see `local.watchdog_event`) and the acknowledgement field names in `var.attempt_acknowledgement`.
- Timing: termination starts at t0 + 55 min toward a t0 + 60 min objective. Scheduler timing and asynchronous termination do not make this a billing cap. An independent human termination fallback is always required.

Terraform cannot enforce the order between applies. Equality checks prove only that the declared values agree. A pre-computed acknowledgement would pass them, so the P13 live gate and human review carry that ordering.

## Backend, state, and lock files

- The backend block is partial: `backend "s3" { encrypt = true, use_lockfile = true }`. `bucket`, `key`, and `region` must come from a human-approved `-backend-config` file kept outside this repository. Run init with `-input=false` so a missing value fails instead of prompting. There is no local-state fallback, and no state infrastructure is created here.
- Separation: one state object per environment, account, and Region, for example `scholarchain/<environment>/<account>/us-east-1/emr-b2/terraform.tfstate`. It never shares a key or prefix with the vector root. Only the `default` workspace is used.
- State locking uses the S3 lock file (`use_lockfile`), not DynamoDB.
- `.terraform.lock.hcl` does not exist yet. The first approved `terraform init` generates it. `infra-engineer` reviews it and keeps it in `infra/emr-b2/` as the owner of this path.
- Gates before any init: a human approves the state bucket (created outside this root), its versioning and retention, the state key, and the account and Region.

## Network

- Dedicated VPC with DNS support and hostnames, two private subnets in two explicit AZ inputs, one private route table each, and an S3 gateway endpoint on both. No interface endpoints, no public IP mapping, no SSH key, and no ingress from any CIDR.
- `attempt_az` selects one AZ per attempt. The temporary NAT, its subnet, and the only private default route are in that AZ.
- Security groups have no inline rules and set `revoke_rules_on_delete = true`. Declared rules: all traffic between primary and core, tcp/8443 from service access to primary and core, and tcp/9443 from primary to service access (needed for a private subnet). Egress is tcp/443 to `0.0.0.0/0` from primary and core. The NAT does not restrict destinations.
- EMR adds and maintains any rules it considers missing on EMR-managed groups, which may include broader egress than declared. The provider removes the default allow-all egress at creation; EMR may re-add rules afterward. The observed rule set is a runtime gate. Rules are separate resources, so security groups never reference each other and no SG or ENI dependency cycle is declared.

## Storage and retention

- Dedicated bucket: SSE-S3 (AES256, SSE-C blocked), versioning enabled, all four public access blocks on, `force_destroy = false`, and `prevent_destroy = true`. `kmsKeyRef` is null, and no KMS key is created.
- Prefixes: `artifacts/<sourceDigest>/` and `runs/<attemptId>/{inputs,outputs,checkpoints,spark-events,emr-logs,control,receipts}/`.
- The bucket policy denies non-HTTPS access for everyone. For the four B2 roles it denies version purge, deletes under every retained prefix, and retention changes. Cluster nodes may delete only under this attempt's `checkpoints/`. The proposed operator policy denies all deletes and retention changes.
- Retention is independent of compute cleanup. No lifecycle rule exists. The seven-day figure is a cost estimate, not deletion authority.
- Runtime gate: if the Spark output committer needs deletes under `outputs/`, that requires a reviewed change.

## IAM

- `scholarchain-b2-emr-service`: trust limited by `aws:SourceAccount` and `aws:SourceArn` for EMR in this account and Region. `AmazonEMRServicePolicy_v2` acts only on resources tagged `for-use-with-amazon-emr-managed-policies = true`, so the VPC, subnets, security groups, and cluster carry that tag. An inline policy grants `iam:PassRole` for the B2 instance role to EC2 only.
- `scholarchain-b2-emr-ec2` with an instance profile: read-only access to the AWS-owned EMR platform objects (pending verification), plus an attempt- and digest-scoped bucket policy created only with the cluster.
- `scholarchain-b2-watchdog-lambda`: write its own logs, ListClusters and EC2 Describe on `*` (required by AWS), EMR reads on this account and Region, and SNS publish. When armed, it also gets this attempt's intent read, receipt write, and TerminateJobFlows only on a cluster tagged with this attempt and root. It has no RunJobFlow, PassRole, or EC2 delete or terminate.
- `scholarchain-b2-watchdog-scheduler`: trust limited to the B2 schedule group in this account. It may invoke only the watchdog.
- EC2 and Lambda trust carry no SourceAccount or SourceArn condition, because support was not confirmed from the cached documentation.
- No human principal is created. `b2_operator_policy_proposed_json` is an unattached proposal for a future operator, staging, and termination principal.
- Pending verification: account, trust conditions, permissions boundary (`iam_permissions_boundary_arn`), the live `AmazonEMRServicePolicy_v2` content, and current Service Authorization Reference resource and condition support for every action.

## Cluster

- us-east-1, `emr-7.14.0`, Hadoop and Spark. One primary and two core `c4.2xlarge` On-Demand nodes. No task nodes, Spot, or scaling.
- Step concurrency 1, termination protection off, keep-alive on for P13 steps, idle auto-termination at 300 s. No steps are declared, and `ignore_changes = [step]` keeps externally added steps from forcing replacement.
- Each node gets one 64 GiB gp3 data volume at 3000 IOPS and 125 MiB/s. The root volume is 32 GiB. Provider v6.44.0, per the cached doc, exposes only `ebs_root_volume_size`, so the requested gp3 type, 3000 IOPS, and 125 MiB/s for the root are not declared and must be observed. EBS account defaults are untouched. Real allocation and encryption are runtime gates.
- Closure: P13 terminates explicitly after completion. After any natural or external termination, a later plan may propose creating a new cluster. Set `enable_cluster = false` and require a plan with zero cluster creates before any later apply. The cluster precondition also fails once the intent's t0 + 55 min has passed.

## Spark (proposed)

`spark-defaults`: YARN cluster mode; 2 executors with 2 cores and 6g plus 1024m overhead each; driver 2g plus 512m overhead and 1 core; dynamic allocation, AQE, and off-heap all false; 8 shuffle partitions and default parallelism; event logs to `runs/<attemptId>/spark-events/`. The `spark` classification sets `maximizeResourceAllocation = false`. Steps may override these. The actual NodeManager memory and vcores, and executor placement on two hosts, are runtime gates. The runtime ledger facts (Spark 3.5.8, Scala 2.12.18, Hadoop 3.4.2, Java 17) are inputs. Whether emr-7.14.0 provides them is unverified.

## Contract for P13

`b2_infra_contract` (`b2-infra-contract/v1-draft`) is distinct from `p13_targets`, which this root does not define. The P13 baseline does not support this root yet.

- `config` holds declared values. Every ID or ARN in it comes from a resource attribute and is null when the resource is not declared. None is constructed from names.
- `observed` (cluster, step, application, EC2, EBS, NAT, EIP IDs, deployed code SHA, receipt IDs) is always null here. Only P13 observation receipts fill it, and Terraform state is not one.
- `readiness` holds the blockers, external gates, and fixed `NONE` claims.

## Source versus account verification

| Fact | Source here | Verified against an account |
|---|---|---|
| Provider arguments | Cached v6.44.0 docs (see `DOCS-REFERENCES.md`) | No |
| `emr-7.14.0` availability and its Spark, Hadoop, and Java versions | Work order | No |
| c4.2xlarge offered for emr-7.14.0 in the chosen AZ | Work order | No |
| `AmazonEMRServicePolicy_v2` content and tag rules | Provider doc and work order | No |
| AWS-owned EMR repository buckets | Prior knowledge | No |
| Trust condition support (EMR, Scheduler) | Prior knowledge | No |
| Lambda reserved concurrency of 1 fits the account limit | Not checked | No |
| Account, Region, state backend | Fictional preview only | No |

## Pending producer inputs

Source commit and digest; the JAR pin (bucket, key, version, SHA-256); the input manifest pin; the watchdog ZIP package (P13); the frozen attempt intent (P13); the verified sweep acknowledgement (P13); the notification recipient and its confirmation (human); account, AZs, and bucket name (human); backend configuration and the state bucket (human); the permissions boundary decision (human); the P13 reply on field names and ordering.

## Offline check

The parent runs, from the repository root:

```text
python3 -I infra/emr-b2/checks/static_checks.py
```

Exit 0 means every structural check passes and every negative mutation is detected. Exit 1 means a failure, and exit 2 means a load error. Output lines start with `STATIC-CHECK`, `MUTATION`, or `STATIC-CHECKS`. The author did not run it.
