# infra/emr-b2: independent EMR B2 root (local candidate)

Work order: WO-P12-EMR-B2-HCL-01, the focused repair WO-P12-EMR-B2-HCL-02 for review findings F1-F4, WO-P12-EMR-B2-LOG-CONTRACT-01 (independent HCL and log evidence contract), and WO-P12-EMR-B2-BOOTSTRAP-02 (wiring of the accepted P13 freeze-5 J11 bootstrap, local only). Owner: `infra-engineer`.

## Status

- LOCAL CANDIDATE, UNSTAGED. The HCL-01 candidate received REQUEST_CHANGES (F1-F4). The completed HCL-02 repair is preserved as `docs/agent-runs/phase-12/emr-b2-hcl-01/completed-repair-1/snapshot/` (the parent reports its Linux checker at 14/14 checks and 98/98 mutations). LOG-CONTRACT-01 added the evidence contract. BOOTSTRAP-02 replaces the literal J11 blocker with real, fail-closed wiring (see "J11 bootstrap (BOOTSTRAP-02)"). None of this is re-reviewed. Nothing here is approved for use.
- The cluster phase still cannot be enabled with the bundled inputs: `J11_LOCALIZATION_INPUT_MISSING` and every other preview blocker hold. Enabling needs a staged PRODUCER inventory, real object versions, and every other gate below.
- No Terraform command of any kind was run for this root: no `version`, `fmt`, `init`, `validate`, `plan`, `apply`, or `destroy`. No AWS, STS, or provider call was made. No `.terraform/` directory or `.terraform.lock.hcl` exists. The BOOTSTRAP-02 author ran no command at all, including the offline checkers. For the Ohio successor in `ohio-candidate/`, the offline Python checkers `checks/static_checks.py` and `checks/bootstrap_launcher_checks.py` were later run locally by the Ohio author; their results and the checker file digests are in the section "Offline check results (Ohio successor)" of `OHIO-SHAPE.md`. They are not Terraform, they validate no provider semantics, and they are not an independent review.
- The configuration uses Terraform JSON syntax (`*.tf.json`, <https://developer.hashicorp.com/terraform/language/syntax/json>). JSON parsing and `checks/static_checks.py` check structure and stated invariants only. They do **not** validate Terraform semantics, provider schemas, IAM evaluation, or AWS behavior. `terraform validate` and a reviewed plan remain later gates.
- Every create, arm, and cluster toggle defaults to `false`. The bundled preview inputs are fictional and cannot create anything (see "Readiness").
- Declared booleans, digests, pins, committer settings, and receipts are declarations. They are not proof of cloud enforcement, deployed code identity, committer behavior, delivery of notifications, or a successful watchdog sweep. Later P6 and P13 live gates remain mandatory.

## Independence from the vector root

This root shares no state, backend key, module, data source, or file reference with `infra/terraform`. It reads no remote state, grants nothing to the existing vector roles, holds no S3 Vectors privilege, and does not modify the existing semantic-context or binding bucket policies. The B2 bucket and its single bucket policy are new and dedicated.

## Files

| File | Content |
|---|---|
| `versions.tf.json` | Terraform `~> 1.11.1`, `hashicorp/aws` `= 6.44.0`, partial S3 backend |
| `providers.tf.json` | One `aws` provider: `region`, `allowed_account_ids`, default tags. No credentials |
| `variables.tf.json` | Inputs, five phase toggles, nullable pins and receipts |
| `locals.tf.json` | Names, prefixes, readiness checks (including the J11 blocker), watchdog event binding, the evidence contract, Spark and S3A committer config, every IAM document as JSON |
| `network.tf.json` | VPC, two private subnets, route tables, S3 gateway endpoint, security groups and rules, temporary egress |
| `storage.tf.json` | Dedicated bucket, versioning, SSE-S3, public access block, bucket policy |
| `iam.tf.json` | Four dedicated roles, instance profile, inline policies, one managed attachment |
| `watchdog.tf.json` | SNS, log group, Lambda from a pinned package, invoke config, schedule group, arm schedule, alarms |
| `cluster.tf.json` | `aws_emr_cluster.b2`, the only cluster creation path, with the single J11 bootstrap action |
| `outputs.tf.json` | `b2_infra_contract`, and the unattached `b2_operator_policy_proposed_json` and `b2_collector_policy_proposed_json` |
| `contract/` | Minimal versioned schema and a LOCAL_PREVIEW example contract |
| `examples/LOCAL_PREVIEW.tfvars.json` | Fictional, disabled inputs. Not a real var-file and not auto-loaded |
| `bootstrap/launch_j11.py` | P12 exact-version launcher (Python 3.9+, stdlib only), passed inline to `/usr/bin/python3 -I -c` |
| `checks/static_checks.py` | Standard-library offline checker with negative mutations, notification scenarios, and J11 binding scenarios |
| `checks/bootstrap_launcher_checks.py` | Standard-library fixture checks for the launcher, with a generated fake AWS CLI and an owned stub artifact |
| `DOCS-REFERENCES.md` | Provider v6.44.0 docs for every resource and field used, plus the HCL-02 primary sources |

## Lifecycle phases

| Phase | Toggle | Resources | Plan-time prerequisites | Cost note |
|---|---|---|---|---|
| 1 Foundation and support | `enable_foundation` | VPC, private subnets A and B, private route tables, S3 gateway endpoint, primary, core, and service-access security groups and their 16 standalone rules, bucket and its configuration, EMR service role, EC2 role and instance profile | `input_mode = APPROVED`, two distinct AZs in the Region | Bucket storage and requests only |
| 2 Temporary egress | `enable_temporary_egress` | IGW, egress subnet in the attempt AZ, EIP, zonal NAT, egress route table, private default route in the attempt AZ only | Foundation, APPROVED | NAT hourly and per-GB, EIP hourly |
| 3 Watchdog infrastructure | `enable_watchdog_infrastructure` | SNS topic, email subscription when a non-blank recipient is supplied, log group, watchdog and scheduler roles, Lambda, event invoke config, schedule group, error and throttle alarms | Foundation, APPROVED, pinned `watchdog_artifact` in the B2 bucket | Low |
| 4 Per-attempt arm | `enable_attempt_arm` | `rate(1 minute)` schedule bound to the intent, attempt-scoped watchdog policy, missing-invocation alarm | Watchdog infrastructure, bound `attempt_intent`, a non-blank recipient with a bound `notification_confirmation`, source, JAR, and input pins | Low |
| 5 Cluster | `enable_cluster` | Attempt-scoped instance S3 policy, `aws_emr_cluster.b2` | Zero readiness blockers, acknowledgement naming the declared function version, intent deadline not passed | 3 x m5.xlarge On-Demand plus EMR fee and EBS |

Phases are separate toggles so each can be planned and reviewed alone. The intended order is 1, 2 and 3 (either order), then 4, then 5. Enabling several phases in one plan is not forbidden; ordering inside a plan comes from references and `depends_on`.

## Readiness

`local.readiness_checks` maps each blocker code to a condition. `b2_infra_contract.readiness` reports `NOT_READY` with the true codes, or `DECLARATION_READY` only when none is true. The codes are `INPUT_MODE_NOT_APPROVED`, the four `*_DISABLED` phase codes, `SOURCE_PIN_MISSING`, `JAR_PIN_MISSING`, `JAR_PIN_BINDING_MISMATCH`, `INPUT_PIN_MISSING`, `INPUT_PIN_BINDING_MISMATCH`, `J11_LOCALIZATION_NOT_WIRED` (structural guard, false while wired), `J11_LOCALIZATION_INPUT_MISSING`, `J11_LOCALIZATION_BINDING_MISMATCH`, `J11_LOCALIZATION_SOURCE_PIN_MISMATCH`, `WATCHDOG_ARTIFACT_MISSING`, `WATCHDOG_ARTIFACT_BINDING_MISMATCH`, `ATTEMPT_INTENT_MISSING`, `ATTEMPT_INTENT_BINDING_MISMATCH`, `ATTEMPT_ACKNOWLEDGEMENT_MISSING`, `ATTEMPT_ACKNOWLEDGEMENT_BINDING_MISMATCH`, `NOTIFICATION_RECIPIENT_MISSING`, `NOTIFICATION_CONFIRMATION_MISSING`, and `NOTIFICATION_CONFIRMATION_BINDING_MISMATCH`.

- Every binding check fails closed: an unreadable or null field counts as a mismatch.
- The acknowledgement is a receipt object, not a flag. It must match the attempt, account, Region, intent key, version, and SHA-256, the watchdog package SHA-256, the schedule name, and a versioned receipt under `runs/<attemptId>/receipts/`. The cluster also requires it to name the declared published function version.
- `DECLARATION_READY` means only that the declared inputs are internally consistent. `externalGatesPending` lists what no declaration can prove, and `deploymentClaim`, `liveProtectionClaim`, and `watchdogSweepClaim` are always `NONE`.
- A plan with `enable_cluster = true` fails while any blocker remains. A plan with any phase toggle on fails in LOCAL_PREVIEW mode. The preview account `000000000000` also fails the provider's `allowed_account_ids` check against any real account.

### J11 bootstrap (BOOTSTRAP-02)

Why: at P6 source `5146619` the graph and R4 jobs read the resolution run from a local POSIX path that every eligible driver and executor host must see, and S3 is outside that reader (`docs/agent-runs/phase-12/emr-b2-hcl-01/P6-IO-SOURCE-EVIDENCE.json`, `ResolutionReader.scala` lines 42-46). So J11 must be localized on every eligible host before the workload starts.

Accepted inputs (re-hashed by the parent; the author re-hashed nothing): P13 baseline `578b5065…995c`; freeze-5 candidate manifest `181b183a…658ce8` (25/25 source files); artifact `j11-localization-bootstrap.sh`, 328883 bytes, SHA-256 `3769e96a…cef92da`; owner acceptance record005 `a3b61bb8…711f60a`; P6 source `5146619…c9fe` and JAR `88bd0e4b…1fa2` only; the P6 raw TSV `d8c57225…6feb` (4520 B, 30 entries, 61960099 file bytes), whose request is CLOSED. The parent's `P6-J11-OWNER-HANDOFF.json` was read from `docs/agent-runs/phase-12/emr-b2-hcl-01/`; record005 and records 003/004 were not located by exact path, so their retained limits are carried from the work order and `bootstrap-1/P13-FREEZE5-INTAKE.json`.

Four separate states (`config.j11Localization.states`): local structure wired (`true`), declared input consistency (`NOT_DECLARED`, `INCONSISTENT`, or `CONSISTENT`), accepted P13 local evidence (owner-accepted, not rerun by P12), and EMR readiness (`NOT_OBSERVED`, always, in this root).

#### Bound inputs: `var.j11_localization` (nullable, default null)

- `artifact {bucket, key, version_id, sha256, size_bytes}`: SHA-256 and size must equal the accepted freeze-5 values. The key is exactly `artifacts/<artifact SHA-256>/j11-localization-bootstrap.sh`. This digest is not `var.source_digest`, and a binding where the two are equal is a mismatch, so the digest domains stay distinct.
- `inventory {bucket, key, version_id, sha256, inventory_class}`: class `PRODUCER` only (LOCAL_SOURCE and SYNTHETIC refused), a real object version (not empty, not `null`), a 64-character lowercase SHA-256, and a key under `runs/<attemptId>/inputs/j11/`.
- `producer_run_prefix`: under the same attempt's `inputs/j11/` subtree, ending in `/`, and not containing the inventory key. The node role can read no entry outside `runs/<attemptId>/inputs/*`, so entries elsewhere fail at runtime.
- `java_path`, `aws_cli_path`: explicit absolute normal paths. Their availability on the node is unverified.
- Keys and prefixes may use letters, digits, `.`, `_`, `=`, `-`, and `/` separators, and no segment may start with a dot, so traversal, query (`?`), fragment (`#`), and control characters are refused. A PRODUCER inventory cannot belong to an attempt whose ID starts `local-` or `synthetic-` (P13 label rule).
- Every object lives in the dedicated `var.bucket_name`. No external bucket, key, or KMS expansion. The preview keeps the binding null, and nothing (account, version, staged JSON, receipt) is invented.
- Readiness: `J11_LOCALIZATION_INPUT_MISSING` (null), `J11_LOCALIZATION_BINDING_MISMATCH` (any rule above, fail closed with `try(..., true)`), and `J11_LOCALIZATION_SOURCE_PIN_MISMATCH` (`source_commit` or `job_jar.sha256` differs from the accepted P6 source and JAR). `J11_LOCALIZATION_NOT_WIRED` stays as a guard against reverting `local.j11_localization_wired`. The variable's own validation repeats the self-contained rules so a bad binding fails the plan. Any J11 blocker keeps `NOT_READY`, and the existing cluster and cluster-IAM zero-blocker preconditions are unchanged.

#### Two gates, never merged

- **Pre-create pin gate** (`readinessGates.preCreatePinGate`): the four J11 codes above. It never requires a host receipt, because no host exists before create.
- **Post-node, pre-workload eligible-host gate** (`readinessGates.postNodePreWorkloadHostGate`): the accepted P13 `gate` over every observed driver and executor host (replacements included), its receipts, the inventory, and the inventory SHA-256. It runs after nodes exist and before any workload step. It checks consistency, not authorship. It is `NOT_OBSERVED` here, and its `hostReceipts` and `observedNodes` slots are null.

#### Bootstrap action and launcher

```text
bootstrap_action.path = /usr/bin/python3
bootstrap_action.args = -I -c <file(path.module/bootstrap/launch_j11.py)>
                        --bucket B2 --key artifacts/<SHA>/j11-localization-bootstrap.sh --version-id V
                        --sha256 <SHA> --size 328883 --account-id ACCOUNT --region us-east-2 --aws AWS
                        --
                        <accepted P13 caller-facing argv, below>
```

The launcher (Python 3.9+, stdlib only, about 6 KB):

1. Validates every option against a fixed rule, requires the key's SHA-256 segment to equal `--sha256`, and refuses version `null`. Usage errors exit 64 before any fetch.
2. Creates a new 0700 `mkdtemp` under `/var/tmp` (prefix `scholarchain-b2-j11-launch.`) under `umask 077`.
3. Runs `aws s3api get-object --bucket --key --version-id --expected-bucket-owner --region --cli-connect-timeout 20 --cli-read-timeout 60 --output json <file>` with a 300 s process timeout, `AWS_MAX_ATTEMPTS=2`, and no loop of its own. No other AWS action. No credential appears in code or logs; the CLI uses the instance role.
4. Checks the returned `VersionId` (when one is returned) and `ContentLength` (when returned), then opens the regular file `O_RDONLY|O_NOFOLLOW`, checks the size, hashes the bytes through that descriptor, and rewinds it.
5. Runs `/bin/bash /proc/self/fd/<fd> <argv>` with `pass_fds`, so bash and the header's `awk ... "$0"` self-read open the verified inode, not a replaceable path. The argv is passed as a list with no shell. The artifact's exit status is propagated (a signal maps to 128+n). A 2400 s process-group timeout bounds the artifact.
6. Any failure, mismatch, or timeout exits nonzero (65 fetch, 66 verification, 67 fetch timeout, 68 artifact timeout, 69 not started). Usage (64), fetch (65), verification (66), and fetch-timeout (67) refusals occur before artifact start, and 69 means the artifact process did not start; these run nothing. An artifact timeout (68) or a propagated nonzero artifact status occurs after artifact start and can leave partial effects, including files, receipts, or residue; it does not prove that nothing ran and does not authorize automatic retry. It cleans up nothing. `B2J11L_STEP=` markers on stderr carry the artifact key, version, SHA-256, and size for a future log archive; their delivery is not claimed, and the P13 receipt schema is unchanged (the host receipt carries no artifact version or hash).

Remaining assumptions, stated plainly: a same-UID or root writer could change the held inode in place before bash reads it; nothing attests hardware; the launcher text and its arguments are trusted from the reviewed HCL and plan and the node image. A newer current object version never runs, because version and SHA-256 are pinned, and a purged pinned version fails closed.

**LOCAL_BOOTSTRAP_PATH_AND_INTERPRETER_UNVERIFIED.** The provider v6.44.0 `emr_cluster` doc (<https://raw.githubusercontent.com/hashicorp/terraform-provider-aws/v6.44.0/website/docs/r/emr_cluster.html.markdown>, `bootstrap_action` `name`, `path`, `args`) and the AWS CLI `create-cluster` doc (<https://docs.aws.amazon.com/cli/latest/reference/emr/create-cluster.html>, bootstrap actions with a local path) describe a local path. The current EMR API page for `ScriptBootstrapActionConfig` (<https://docs.aws.amazon.com/emr/latest/APIReference/API_ScriptBootstrapActionConfig.html>) describes `Path` as an Amazon S3 location. The offline checks do not prove that EMR accepts this local path or this interpreter. This candidate does not switch to an unversioned S3 bootstrap path or add a mutable launcher object. A separate gate, `EMR_BOOTSTRAP_ARGUMENT_LENGTH_LIMIT_UNVERIFIED`, covers the inline launcher text as an argument; the checker's 8192-byte bound is a review heuristic, not an AWS limit. The parent refreshed these URLs; the author did not fetch them.

#### Exact CLI-to-artifact argv (accepted `header.sh` and `cli.py`)

| Artifact argv | Source |
|---|---|
| `--attempt-id` | `var.attempt_id` |
| `--account-id` | `var.account_id` |
| `--region` | `var.region` |
| `--input-inventory-bucket` | `j11_localization.inventory.bucket` |
| `--input-inventory-key` | `j11_localization.inventory.key` |
| `--input-inventory-version-id` | `j11_localization.inventory.version_id` |
| `--input-inventory-sha256` | `j11_localization.inventory.sha256` |
| `--destination` | `/var/tmp/scholarchain-b2/<attemptId>/j11` |
| `--receipts-bucket` | `var.bucket_name` |
| `--receipts-prefix` | `runs/<attemptId>/receipts/j11-localization/` (P13 requires this exact value) |
| `--java` | `j11_localization.java_path` |
| `--aws` | `j11_localization.aws_cli_path` |
| `--create-parents` | flag |

Not passed: the `remote` subcommand and `--work-dir`, `--stdout-path`, `--stderr-path`. The header refuses those three as user arguments and supplies all four itself. No free-form bootstrap-args variable exists.

Destination: `/var/tmp/scholarchain-b2/<attemptId>/j11`. P13 requires world-searchable ancestors; `/var/tmp` is root-owned 1777 with the sticky bit, and created parents are chmod 0755 by the localizer, so `/home` is unsuitable. It is disjoint from the launcher work dirs (`/var/tmp/scholarchain-b2-j11-launch.*`), the header work dirs (`/var/tmp/j11-localization.*`), and the receipts prefix.

#### Accepted P13 limits retained (no P13 fix, no new finding)

- P13 reports 91/91 tests, a real J11 local verification, and CR-J11-5 APPROVE. P12 reran none of them and claims none of them. N2-N6, NB1-NB4, and G1-G12 remain.
- NB4 clarification: the `_read_file` no-follow covers the last component; every freeze-5 caller passes run-root names; placement and VALID rely on the no-follow scan, `rootComponents`, and `canonicalRealPath`. It is not reopened.
- The launcher and the localizer share the EC2 instance role. The separate IAM rows below are review organization, not separate principals. The gate checks consistency, not cryptographic receipt authorship. No per-host IAM isolation is claimed.
- Bash, Python 3.9 or later, Java, the AWS CLI with `--if-none-match`, IMDSv2, and `RENAME_NOREPLACE` lie outside the artifact digest. Java availability at bootstrap, executor locale, live host discovery and replacements, and staged readiness are UNVERIFIED. If Java is absent at bootstrap, P13 refuses (`BAD_JAVA`), the bootstrap action fails, and EMR treats the bootstrap as failed.
- No staged PRODUCER inventory exists. LOCAL_SOURCE verifies 30 local files but cannot feed the remote bootstrap. The PRODUCER schema differs (exact top level and entries, no `localSource` member, no SUPPLEMENTAL role). The TSV binding, coverage (11 COMPLETION_LISTED, 19 NOT_LISTED), and authority (11 completion-pinned, 1 lineage-bound completion, 1 transitively bound job completion, 17 supplemental measured) stay external packaging provenance; NOT_LISTED is not an authority class. A staged inventory must later be validated for the full required reader closure. No remote 30-file success is claimed, and no conversion or S3 version is invented.

#### Encryption

The candidate stays a dedicated SSE-S3 bucket. No new KMS key or service. SSE-KMS is unsupported in this bounded candidate until exact `kms:Decrypt` grants for the artifact and inputs, and `kms:GenerateDataKey` for receipts, are separately reviewed. A bucket default alone does not prove an existing object's encryption, so a future preflight must inspect the exact object versions (`J11_EXACT_OBJECT_VERSION_ENCRYPTION_PREFLIGHT_PENDING`). NB2 stays conditional and is not silently ignored.

### Notification binding (F4)

- `notification_email` stays sensitive. `local.notification_recipient_present` is `try(nonsensitive(length(trimspace(var.notification_email)) > 0), false)`, so a null or blank recipient blocks and creates no subscription.
- `notification_confirmation` carries `subscription_arn`, `topic_arn`, `account_id`, `region`, `recipient_sha256`, `confirmed_at_utc`, and `confirmation_receipt_id`. `recipient_sha256` is the lowercase hex SHA-256 of the exact `notification_email` string as supplied.
- `NOTIFICATION_CONFIRMATION_BINDING_MISMATCH` is true unless the topic equals both the B2 topic name ARN and the declared topic resource ARN; account and Region equal the inputs; the subscription ARN is `<topic ARN>:<subscription UUID>` and equals the declared `aws_sns_topic_subscription.watchdog_email` ARN; `confirmed_at_utc` is RFC 3339; the receipt ID is non-blank; and `sha256(var.notification_email)` equals `recipient_sha256`. Only that equality boolean is wrapped in `nonsensitive()`.
- The arm schedule requires all three notification codes to be false. The contract exposes the subscription and topic ARNs, timestamps, receipt ID, and the `recipientDeclared` and `bindingValid` booleans. It never exposes the recipient or its fingerprint.
- The declared subscription ARN is known only after the subscription exists, so a plan that creates it and arms in one step defers the check to apply, where it fails until the human records the confirmation. Live confirmation (`NOTIFICATION_RECIPIENT_CONFIRMATION`) stays an external gate because a declaration cannot prove delivery.
- Whether the provider records the confirmed ARN (rather than a pending-confirmation placeholder) for an email subscription is a runtime check.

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
- Separation: one state object per environment, account, and Region, for example `scholarchain/<environment>/<account>/us-east-2/emr-b2/terraform.tfstate`. It never shares a key or prefix with the vector root. Only the `default` workspace is used.
- State locking uses the S3 lock file (`use_lockfile`), not DynamoDB.
- `.terraform.lock.hcl` does not exist yet. The first approved `terraform init` generates it. `infra-engineer` reviews it and keeps it in `infra/emr-b2/` as the owner of this path.
- Gates before any init: a human approves the state bucket (created outside this root), its versioning and retention, the state key, and the account and Region.

### Ohio backend status (nothing physical exists or was verified)

- **Declared:** a partial, encrypted S3 backend with `use_lockfile = true`. The root pins no bucket, key or region, and the Ohio candidate does not invent them.
- **Pending, each a separate human decision:**
  - the physical state bucket, created outside this root and outside the B2 evidence bucket;
  - the state key, which must stay separate from the vector root and from the east-1 candidate, and the backend region (us-east-2 is expected, unconfirmed);
  - who bootstraps the state bucket and with which reviewed procedure (there is none yet);
  - the permissions: the operator needs list, get, put and delete on the state key and on its `.tflock` object, and no more than that;
  - recovery: versioning and retention on the state bucket, how a stale lock is cleared, and how state is restored after a failed or interrupted run.
- **Two different lock concepts.** The backend lock (`use_lockfile`) is a `.tflock` object next to the state object that stops concurrent state writes. The dependency lock file `.terraform.lock.hcl` records provider selections and hashes; the first approved `terraform init` generates it, and it protects nothing about state. Neither one proves that an apply is safe or that no cluster exists.
- `use_lockfile` support in Terraform 1.11.1 and the S3 conditional-write behavior it depends on are unverified here. The lock also does not cover resources created outside Terraform, such as steps submitted by the operator.

## Network

- Dedicated VPC with DNS support and hostnames, two private subnets in two explicit AZ inputs, one private route table each, and an S3 gateway endpoint on both. No interface endpoints, no public IP mapping, no SSH key, and no ingress from any CIDR.
- `attempt_az` selects one AZ per attempt. The temporary NAT, its subnet, and the only private default route are in that AZ.
- Security groups have no inline rules and set `revoke_rules_on_delete = true`. Declared rules: all traffic between primary and core in both directions; tcp/8443 from service access to primary and core (egress on service access, ingress on primary and core); tcp/9443 from primary to service access, as egress on primary (`primary_to_service_access_9443`, F1) and ingress on service access. A receiver's ingress alone does not let the sender connect, and AWS requires the primary-to-service-access 9443 egress for custom managed groups on EMR 5.30 through 7.x without adding it automatically (<https://docs.aws.amazon.com/emr/latest/ManagementGuide/emr-man-sec-groups.html>). Egress is tcp/443 to `0.0.0.0/0` from primary and core. The NAT does not restrict destinations.
- The cluster `depends_on` lists all 16 standalone ingress and egress rules of the three groups (F2), so it cannot launch before a required rule exists. Rules depend only on the groups, groups reference no rules, and nothing depends on the cluster, so no cycle exists.
- EMR may add rules it considers missing on EMR-managed groups, which may include broader egress than declared. The provider removes the default allow-all egress at creation; EMR may re-add rules afterward. The observed rule set is a runtime gate.

## Storage and retention

- Dedicated bucket: SSE-S3 (AES256, SSE-C blocked), versioning enabled, all four public access blocks on, `force_destroy = false`, and `prevent_destroy = true`. `kmsKeyRef` is null, and no KMS key is created.
- Retained prefixes: `artifacts/<sourceDigest>/` and `runs/<attemptId>/{inputs,outputs,spark-events,emr-logs,control,receipts}/`.
- Mutable prefixes of this attempt (F3): `runs/<attemptId>/working/` with the declared sub-prefixes `working/outputs/` and `working/spark-events/`, plus `runs/<attemptId>/checkpoints/`. Working objects are not evidence until collected.
- Bucket policy: denies non-HTTPS access for everyone. For the four B2 roles it denies version purge, retention changes, deletes under this attempt's retained prefixes (named literally), and every other delete in the bucket except this attempt's `working/*` and `checkpoints/*` (`NotResource`). The earlier `runs/*/outputs/*` and `runs/*/spark-events/*` patterns were replaced because an IAM resource wildcard spans `/`, so they also matched `runs/<attemptId>/working/outputs/...` and blocked the event-log rename. Because the policy names the attempt literally, changing `attempt_id` updates it in place, and earlier attempts' working and checkpoint objects become delete-protected.
- BOOTSTRAP-02 adds two statements for every principal (`Principal: "*"`, no principal condition):
  - `DenyJ11ProtectedDeleteAndVersionPurgeForEveryone`: `s3:DeleteObject` and `s3:DeleteObjectVersion` on the exact accepted artifact key and on `runs/<attemptId>/inputs/j11/*`.
  - `RequireIfNoneMatchForJ11ProtectedAndHostReceiptCreation`: `s3:PutObject` is denied on the artifact key, `runs/<attemptId>/inputs/j11/*`, and `runs/<attemptId>/receipts/j11-localization/*` when `s3:if-none-match` is absent (`Null` true) and `s3:ObjectCreationOperation` is true. Per the AWS conditional-write enforcement page (<https://docs.aws.amazon.com/AmazonS3/latest/userguide/conditional-writes-enforce.html>), that key exempts multipart initiation and parts from the header rule while completion stays conditional. CopyObject cannot target these prefixes, and no new code uses Copy. These rules do not touch `working/*`, `checkpoints/*`, or EMR log delivery under `emr-logs/`.
  - Limits: a principal allowed to change the bucket policy or IAM can remove these denials (policy-admin bypass), so the human mutation-control hold stays explicit. No Object Lock, legal hold, lease, SCP, or new CMK is required or added. The policy names the attempt literally, so changing `attempt_id` moves the inputs/j11/ protection to the new attempt. Whether S3 populates `s3:ObjectCreationOperation` exactly as documented is unverified against an account.
- Retention is independent of compute cleanup. No lifecycle rule exists. The seven-day figure is a cost estimate, not deletion authority.

## IO and committer (expected configuration, not execution evidence)

- Spark 3.5.8 finalizes a single event log by renaming `<app>.inprogress`; Hadoop 3.4.2 S3A implements rename as copy plus delete; EMR 7.14 uses S3A for S3 schemes by default. So `spark.eventLog.dir` points at `s3a://<bucket>/runs/<attemptId>/working/spark-events/` with `spark.eventLog.rolling.enabled=false`. Checkpoints stay at `runs/<attemptId>/checkpoints/`. Runtime output, checkpoint, and event paths use explicit `s3a://`. `log_uri` stays `s3://` because EMR, not Spark, pushes those logs.
- Intended committer (EMR documented default for `s3a` since 6.15): `MagicCommitProtocol`, which uses MagicV2. `core-site` pins `mapreduce.outputcommitter.factory.scheme.s3a=org.apache.hadoop.fs.s3a.commit.S3ACommitterFactory`, `fs.s3a.committer.magic.enabled=true`, `fs.s3a.committer.name=magicv2`, and `fs.s3a.committer.magic.track.commits.in.memory.enabled=true`. `spark-defaults` pins `spark.sql.execution.datasources.SQLEmrOptimizedCommitProtocol.leverageMagicCommitProtocol=true` and `spark.hadoop.mapreduce.fileoutputcommitter.marksuccessfuljobs=true`. It is not the generic rename-based `FileOutputCommitter` and not the EMRFS optimized committer. Overwrite-and-commit is not enabled: P6 writes with `errorifexists`, so each attempt and run needs a fresh working output path.
- P6 producer requirements (source `5146619fcde560ecb019e084b67965331248c9fe`, `CollabOutputs.scala`): the output filesystem comes from the output URI; Parquet is written with `errorifexists`; two closed-world listings, readback, and digests follow; `<table>/_SUCCESS` must be present when the write completes, including for empty tables; the manifest is written last. The reader also requires the markers, rejects unlisted files and directories, and does not require a zero-length marker. Never fabricate `_SUCCESS` after a failure, and never filter leftover files to pass.
- MagicV2 commits through multipart upload. Task-committed files can remain after a job failure, and unfinished multipart uploads can incur charges.
- UNVERIFIED until a real EMR run (`P6_IO_RUNTIME_VERIFICATION_PENDING`): the committer class actually selected, the exact temporary key patterns, `_SUCCESS` content, whether the working spark-events directory must exist before Spark starts, whether a crashed run leaves an `.inprogress` object or only an unfinished upload, S3A directory-probe and directory-marker behavior on keys outside `working/*` (for example `runs/<attemptId>/checkpoints` without a trailing slash), and whether emr-7.14.0 provides Spark 3.5.8, Scala 2.12.18, Hadoop 3.4.2, and Java 17.

## Collection and publication contract (proposed P13 consumer)

`b2_infra_contract.config.collection` is a minimal contract for the proposed P13 executable collector. Nothing here implements collection or changes P13 (`P13_COLLECTION_PUBLICATION_IMPLEMENTATION_PENDING`).

- Sources: `workingOutputsPrefix`, `workingSparkEventsPrefix`, and `emrLogsPrefix`. Destinations: the retained `outputsPrefix` and `sparkEventsPrefix`.
- Receipts: `runs/<attemptId>/receipts/collection/` and `runs/<attemptId>/receipts/publication/`, outside the graph, R4, and working trees. No sidecar or receipt goes inside a closed-world run tree.
- `receipts/collection/` holds the per-step submit, config, clock, J11, checkpoint, log-inventory, and source-to-retained mapping receipts. The existing `receipts/publication/` prefix stays as a compatible external record of the publication outcome. That record is written last and references collection receipts by key, versionId, and SHA-256. No receipt moves, and neither prefix is inside a producer tree or the J11 closure.
- The output inventory enumerates and hashes the graph files and graph manifest, the R4 summary, every R4 Parquet part (the R4 summary pins the graph manifest, not every R4 part), table `_SUCCESS` markers, the final or partial Spark event log, EMR logs, and required diagnostics. It preserves exact bytes, relative paths, and the graph manifest and digests. The input inventory (`inputInventoryMustInclude`) holds the submitted JAR, the full J11 closure, and J09. J11 is an input, not an output.
- Each mapping records the source and retained bucket, key, and versionId, plus `relativePath`, `sizeBytes`, SHA-256, the readback result, and the attempt, run, window, package, and input pins.
- Producer COMPLETE, R4 PASS, and publication COMPLETE are separate outcomes, each needing fresh receipts. Publication COMPLETE requires the expected file set, destination readback, SHA-256 match, a closed-world destination listing, per-step submit and config receipts, per-node clock receipts, J11 localization receipts, the graph checkpoint inventory, resolved required log items, and proven log finalization, aggregation, and delivery. A byte-copy success is not complete evidence.
- Failure and crash evidence is collected as found and preserved as PARTIAL with a reason and its known coverage. Collection never waits for log finalization. Unproven finalization, aggregation, or delivery keeps publication INCOMPLETE.
- b22/window 1973-2025 is reference only. A new attempt needs new producer, R4, and publication receipts, and b22 receipts are never mixed in.
- Publisher: no principal exists. `b2_collector_policy_proposed_json` is an unattached proposal for a future human-selected collector principal. It allows reads of this attempt's working sources, EMR logs, and retained destinations; prefix-limited listing; and PutObject to this attempt's retained `outputs/`, `spark-events/`, and `receipts/` only when `s3:if-none-match` is present (create-only). It denies every delete, `DeleteObjectVersion`, and policy or retention change. The existing operator policy cannot publish to these destinations and is not a collector. Creating any principal or role needs an owner decision.
- Transport: this conditional publish does not imply CopyObject compatibility. A direct CopyObject to a conditional-write-enforced prefix fails (<https://docs.aws.amazon.com/AmazonS3/latest/userguide/conditional-writes-enforce.html>). The intended future transport is a version-pinned GetObject followed by an exact-byte conditional PutObject, or a separately verified conditional multipart completion. Nothing here implements either. `s3:if-none-match` condition-key support for each path the collector would use remains to be verified.

## Evidence contract (P12/P13/P15 design, exported)

`b2_infra_contract.config.collection.evidenceContract` comes from `local.evidence_contract` (`b2-evidence-contract/v1-draft`, design status `P15_ACCEPTED_DESIGN_P13_IMPLEMENTATION_PENDING`). It exports intended values and the REQUIRED future evidence. Every receipt slot (`receipts`, `hostReceipts`) is null, and `observedValuesInThisOutput` is `NONE`. P15 accepted the design and did not independently reverify this snapshot or any deployment. The source checks are P12's.

- Config layers stay distinct. Intended config is the HCL declaration (`config.spark`, `config.io`). Submitted config is a per-step P13 receipt. Runtime-effective config is observed from the running application and stays `UNKNOWN` until observed. The intended value is never a submit receipt.
- Per-step JAR receipt (`stepSubmission`): each graph and R4 step records `attemptId`, `graphRunId`, `stepId`, exact `argv`, the source artifact locator and version, the resolved submitted JAR location, `sizeBytes`, `actualSubmittedJarSha256`, and the verification time, plus the application and application-attempt IDs when observed. The selected expected SHA-256 is `88bd0e4b6e9f80fd016222dc980af6a5f180004e9a78a6db3d6ee95defab1fa2`. The receipt binds the bytes actually resolved and handed to submission, under an immutable hold or a version-pinned materialization. A global expected SHA, or a later hash of a mutable key, is insufficient. No submitter is implemented.
- Submitted config (`submittedConfig`): each step stores the actual submitted argv and properties with file digests, plus the resolved submitted Spark settings. Those cover an explicit `spark.sql.adaptive.enabled=false` for BOTH graph and R4; the event-log dir, enabled, and rolling settings; and the executor, driver, parallelism, and committer settings. Per the work order, `CollabGraph.scala` lines 130-136 disable adaptive broadcast and runtime bloom filters, not full AQE, so the contract does not treat the producer as turning AQE off. Secrets, if a future config holds any, are recorded as a key with a redaction marker. None exist now.
- Node clocks (`nodeClocks`): each eligible node records its clock source or reference, `observedAtUtc`, synchronization state, the observed offset with units and its sign and reference convention, uncertainty when available, and a raw measurement receipt or hash. An unavailable value is `UNKNOWN` or null, never zero. Samples are taken before the workload and at final collection when available. A replacement node needs its own measurement. The contract sets no numerical tolerance, makes no continuous-synchronization claim, and correlates identity by IDs, not by timestamps alone.
- Graph checkpoint inventory (`checkpointInventory`): this project's design contract requires it. It is not a separately established course rule. It records the declared root (`checkpointsUri`), the actual resolved Spark directory including its generated child path, the filesystem, attempt and application identity, capture time, a recursive listing (relative path, type, size, and object version where applicable), and hashes of retained files. The receipt goes under `receipts/collection/`, outside the producer graph and R4 trees and the J11 closure. A missing listing is a collection gap, not verified-empty. The contract does not imply that executor `localCheckpoint` or cache data lives in the shared root. Required inputs and checkpoints are preserved through recomputation and readback, and no cleanup authority exists.
- Layout under `runs/<attemptId>/` (P15-accepted): `working/spark-events/`, `working/outputs/graph/`, and `working/outputs/r4/`; retained `spark-events/`, `outputs/graph/`, and `outputs/r4/`; `receipts/collection/`; and `emr-logs/` with the observed cluster and step child paths. Producer bytes, relative paths, and the graph manifest are preserved. Any original-root mapping is an external receipt, never a manifest rewrite.
- Two-worker proof (`twoWorkerEvidence`) joins successful task attempts to executor IDs and lifetimes, then to YARN containers, then to two distinct observed EC2 worker IDs in the same execution. A configured executor count is insufficient. Failed and retried diagnostics are preserved too.
- Owners: P12 owns infrastructure, routing, IAM, and intended config. P13 owns capture transport, submission, localization, receipts, and the publication implementation. P6 owns producer, R4, and file-set rules and the full J11 closure. P15 owns evidence assessment. Only J11 localizer code is separately authorized to P13. Collector and D6 code remain unauthorized.

## Log delivery and completeness (configured, not observed)

`evidenceContract.logDelivery` is a compact plan. Each channel states what is configured and makes no universal filename assumption.

| Channel | Configured here | Expected location | Status |
|---|---|---|---|
| EMR step logs | `log_uri` | `<LogUri>/<clusterId>/steps/<stepId>/`: controller, stdout, stderr, syslog where applicable | Standard EMR archive. Completeness and finalization need runtime evidence. |
| EMR node logs | `log_uri` | `<LogUri>/<clusterId>/node/<instanceId>/...`: bootstrap, daemon, and instance-state logs | EMR 6.9 and later document automatic archival on scale-down. That is not a hard completeness deadline. |
| Container logs | Documented path only. This root has no explicit `yarn-site` aggregation config. | `<LogUri>/<clusterId>/containers/...`: stdout, stderr, launch diagnostics | Effective aggregation, retention, and coverage of the AM, driver, executors, and failed or pre-registration attempts need runtime evidence. `yarn logs` retrieval of the EMR S3 archive is not assumed. |
| Spark event log | `spark.eventLog.dir` | `working/spark-events/` (Spark's direct write, separate from LogUri) | The collector verifies and publishes the retained events. |
| CloudWatch EMR streaming | Not configured | None | Nothing is added to close this gap. The watchdog's CloudWatch logs are not Spark or R4 logs. |

- P13 must capture explicitly: submitted JAR, config, and argv receipts; per-node clocks; J11 localization receipts and diagnostics; YARN app, attempt, and container diagnostics and identity mappings; the checkpoint location and listing; required logs that are missing from or unfinalized in the standard archive; and required local streams not proven archived before node or container loss. Cluster and step API states and reclamation records are independent durable observations.
- The expected inventory derives from the actual topology, steps, applications, attempts, containers, and localization participants, including replacements and failures. Each expected item has exactly one state: `COLLECTED`, `VERIFIED_EMPTY`, `NOT_APPLICABLE` (reason required), `PENDING`, or `MISSING`. Missing is not empty. A required item that is pending or missing, or unproven finalization, aggregation, or delivery, keeps publication INCOMPLETE.
- Successful-log gate: it applies only AFTER the actual writer is verified single-file and nonrolling. It then requires a final object without `.inprogress`, a parseable full event stream, matching application and attempt IDs, `ApplicationEnd`, and an exact source-version and hash binding to the retained copy. `ApplicationEnd` alone does not show successful producer work.
- The independent watchdog deadline overrides collection and is never extended to wait for logs. PARTIAL and INCOMPLETE evidence is preserved with exact gaps. A terminal cluster state or two unchanged listings cannot establish delivery completion, and no AWS upload-complete sentinel is invented.
- Sources (cited from the work order, not fetched by the author): <https://docs.aws.amazon.com/emr/latest/ManagementGuide/emr-plan-debugging.html>, <https://docs.aws.amazon.com/emr/latest/ManagementGuide/emr-manage-view-web-log-files.html>, <https://spark.apache.org/docs/3.5.8/monitoring.html>. No claim from newer EMR 8 releases is carried into 7.14.

## Cost delta (F3)

- No new paid service. Working copies, retained copies, noncurrent object versions, and unfinished multipart uploads can coexist.
- The bucket is versioned, has no lifecycle rule, and B2 roles cannot purge versions, so working objects deleted or overwritten by the event-log rename or cleanup stay billable as noncurrent versions. Unfinished multipart uploads stay billable until aborted.
- Formula for the extra S3 cost (prices and quantities are inputs, not asserted here): `extraUsd = storageUsdPerGbMonth * (workingGb + retainedGb + noncurrentGb + unfinishedMultipartGb) * storedDays / 30 + putClassUsdPer1000 * (put + copy + createMultipart + uploadPart + completeMultipart + list) / 1000 + getClassUsdPer1000 * get / 1000`.
- A baseline estimate is not actual cost. The seven-day figure grants no deletion authority. No claim is made about remaining budget or credits.
- BOOTSTRAP-02 adds no paid service and no capacity. Per bootstrapping node it adds one 328883-byte artifact version GET, the inventory and entry version GETs, one receipt PUT (plus a read-back only after a 412), and the bootstrap minutes inside the existing cluster-hour estimate. These are inputs to the existing formula, not actual spend or available credit.
- Account and budget: the personal account is chosen. Billing of 0 payable and 100 credit is OWNER-REPORTED only and not verified here. The combined cap of 25 is unchanged. `HUMAN_DATED_BUDGET_APPROVAL` stays open.

## IAM

- `scholarchain-b2-emr-service`: trust limited by `aws:SourceAccount` and `aws:SourceArn` for EMR in this account and Region. `AmazonEMRServicePolicy_v2` acts only on resources tagged `for-use-with-amazon-emr-managed-policies = true`, so the VPC, subnets, security groups, and cluster carry that tag. An inline policy grants `iam:PassRole` for the B2 instance role to EC2 only.
- `scholarchain-b2-emr-ec2` with an instance profile: read-only access to the AWS-owned EMR platform objects (pending verification), plus an attempt-scoped bucket policy created only with the cluster. It reads only pinned artifacts and this attempt's inputs; creates, reads, overwrites, and deletes only this attempt's `working/*` and `checkpoints/*` objects, including multipart abort and part listing; and appends to `emr-logs/` without delete. It has no write on retained `outputs/` or `spark-events/`, no `DeleteObjectVersion`, and bucket-level `ListBucketMultipartUploads` only (no prefix support is assumed). Read-only access to inputs and artifacts does not prove staging-publisher immutability, which is a separate gate.
- BOOTSTRAP-02 node-role mapping (one principal; the launcher and localizer rows are review organization only):

  | Need | Statement | New or existing |
  |---|---|---|
  | Launcher: exact-version GET of the artifact | `ReadOnlyAcceptedJ11BootstrapArtifactExactKey`: `s3:GetObject`, `s3:GetObjectVersion` on `artifacts/<accepted SHA>/j11-localization-bootstrap.sh` only | New |
  | Localizer: inventory and producer entry version GETs | `ReadOnlyPinnedArtifactsAndAttemptInputs`: `s3:GetObject`, `s3:GetObjectVersion` on `runs/<attemptId>/inputs/*`, which covers `inputs/j11/` | Existing (union) |
  | Localizer: host receipt creation | `CreateOnlyJ11LocalizationHostReceipts`: `s3:PutObject` on `runs/<attemptId>/receipts/j11-localization/i-*.json` only when `s3:if-none-match` is present | New |
  | Localizer: 412 read-back | `ReadBackJ11LocalizationHostReceipts`: `s3:GetObject`, `s3:GetObjectVersion` on the same pattern | New |
  | Listing | `ListPinnedArtifactAndAttemptPrefixes` (`runs/<attemptId>/*`) and bucket-level `ListBucketMultipartUploads` | Existing (union; the new localizer scope adds none) |

  The new J11 statements grant no delete, version purge, List, multipart, Copy, or bucket mutation, and no vector action. The existing Spark working, checkpoint, and EMR log permissions are unchanged. IAM `*` spans `/`, so `i-*.json` would also match a deeper key; P13 builds the key from an `i-[0-9a-f]{8,17}` instance ID. IAM cannot distinguish the launcher from the localizer, and it cannot forbid multipart initiation merely through `s3:PutObject`; the client behavior relied on is P13's single `s3api put-object` with `If-None-Match: *`.
- The unattached operator proposal gains `StageAcceptedJ11BootstrapArtifactCreateOnly` (`s3:PutObject` on the exact artifact key only with `s3:if-none-match` present) and `ReadAcceptedJ11BootstrapArtifact` (`GetObject`, `GetObjectVersion`), because its existing `artifacts/<sourceDigest>/*` scope does not cover a different digest domain. Its existing unconditional `PutObject` on `runs/<attemptId>/inputs/*` is now conditional for `inputs/j11/` through the bucket policy. It stays unattached with no invented principal. No collector role is created, and the collector proposal is unchanged.
- `scholarchain-b2-watchdog-lambda`: write its own logs, ListClusters and EC2 Describe on `*` (required by AWS), EMR reads on this account and Region, and SNS publish. When armed, it also gets this attempt's intent read, receipt write, and TerminateJobFlows only on a cluster tagged with this attempt and root. It has no RunJobFlow, PassRole, or EC2 delete or terminate.
- `scholarchain-b2-watchdog-scheduler`: trust limited to the B2 schedule group in this account. It may invoke only the watchdog.
- EC2 and Lambda trust carry no SourceAccount or SourceArn condition, because support was not confirmed from the cached documentation.
- No human principal is created. `b2_operator_policy_proposed_json` and `b2_collector_policy_proposed_json` are unattached proposals.
- Pending verification: account, trust conditions, permissions boundary (`iam_permissions_boundary_arn`), the live `AmazonEMRServicePolicy_v2` content, and current Service Authorization Reference resource and condition support for every action.

## Cluster

- us-east-2 (Ohio), `emr-7.14.0`, Hadoop and Spark. One primary and two core `m5.xlarge` On-Demand nodes (12 vCPU against the owner-observed 16 Standard On-Demand vCPU quota; account evidence unverified). No task nodes, Spot, or scaling.
- Step concurrency 1, termination protection off, keep-alive on for P13 steps, idle auto-termination at 300 s. No steps are declared, and `ignore_changes = [step]` keeps externally added steps from forcing replacement.
- Each node gets one 64 GiB gp3 data volume at 3000 IOPS and 125 MiB/s. The root volume is 32 GiB. Provider v6.44.0, per the cached doc, exposes only `ebs_root_volume_size`, so the requested gp3 type, 3000 IOPS, and 125 MiB/s for the root are not declared and must be observed. The default AMI's actual root type is unobserved (the contract carries `observedType: null`), so the root is priced at the higher plausible default until it is observed. EBS account defaults are untouched. Real allocation and encryption are runtime gates.
- Closure: P13 terminates explicitly after completion. After any natural or external termination, a later plan may propose creating a new cluster. Set `enable_cluster = false` and require a plan with zero cluster creates before any later apply. The cluster precondition also fails once the intent's t0 + 55 min has passed.

## Spark (proposed)

`spark-defaults` (intended config only; per-step submitted settings are a separate P13 receipt, and runtime-effective values stay `UNKNOWN` until observed): YARN cluster mode; 2 executors with 2 cores and 6g plus 1024m overhead each; driver 2g plus 512m overhead and 1 core; dynamic allocation, AQE, and off-heap all false; 8 shuffle partitions and default parallelism; event logs to the working prefix over `s3a` with rolling off; the magic commit protocol flag; `marksuccessfuljobs=true`. The `spark` classification sets `maximizeResourceAllocation = false`, and `core-site` carries the S3A committer settings. Steps may override these. The actual NodeManager memory and vcores, and executor placement on two hosts, are runtime gates.

`yarn-site` (intended config only; runtime-effective values stay `UNKNOWN` until observed): the Ohio shape sets the worker `yarn.nodemanager.resource.memory-mb` to 12288 and `cpu-vcores` to 4, the scheduler minimum and increment to 256 MiB and the scheduler maximum to 12288 MiB. They come from `local.yarn_site`, appear in the contract `config.yarn`, and are pinned by the schema and the static checker. Whether EMR honors each property and normalizes containers as modeled is unverified. `OHIO-SHAPE.md` has the placement arithmetic.

## Contract for P13

`b2_infra_contract` (`b2-infra-contract/v1-draft`) is distinct from `p13_targets`, which this root does not define. The P13 baseline does not support this root yet.

- `config` holds declared values. Every ID or ARN in it comes from a resource attribute or a declared input and is null when not declared. None is constructed from names. It includes `workingOutputsPrefix` and `workingSparkEventsPrefix` next to the retained `outputsPrefix` and `sparkEventsPrefix`, plus the `io`, `collection`, and `costDelta` sections described above and the `notificationAcknowledgement` projection.
- `observed` (cluster, step, application, EC2, EBS, NAT, EIP IDs, deployed code SHA, receipt IDs) is always null here. Only P13 observation receipts fill it, and Terraform state is not one.
- `readiness` holds the blockers (the preview includes `J11_LOCALIZATION_INPUT_MISSING`), external gates, and fixed `NONE` claims. `declarationReadiness` may be `DECLARATION_READY` only with zero blockers; a disabled LOCAL_PREVIEW is always `NOT_READY`. Neither value is EMR or host readiness. The external gates include `P6_IO_RUNTIME_VERIFICATION_PENDING` and `P13_COLLECTION_PUBLICATION_IMPLEMENTATION_PENDING`; the LOG-CONTRACT-01 additions `P13_CAPTURE_TRANSPORT_PENDING`, `P13_PER_STEP_SUBMIT_JAR_CONFIG_AND_ARGV_RECEIPTS_PENDING`, `P13_PER_NODE_CLOCK_RECEIPTS_PENDING`, `P13_GRAPH_CHECKPOINT_INVENTORY_PENDING`, `LOG_FINALIZATION_AGGREGATION_AND_DELIVERY_COMPLETION_UNPROVEN`, `TWO_DISTINCT_WORKER_SUCCESSFUL_TASK_JOIN_PENDING`, `P15_FRESH_EVIDENCE_ASSESSMENT_PENDING`, and `HUMAN_DATED_BUDGET_APPROVAL`; and the BOOTSTRAP-02 gates `P6_J11_STAGED_PRODUCER_INVENTORY_AND_OBJECT_VERSIONS_PENDING`, `J11_EXTERNAL_PACKAGING_PROVENANCE_PENDING`, `J11_ARTIFACT_UPLOAD_VERSION_AND_PRE_CREATE_VERIFICATION_PENDING`, `J11_EXACT_OBJECT_VERSION_ENCRYPTION_PREFLIGHT_PENDING`, `LOCAL_BOOTSTRAP_PATH_AND_INTERPRETER_UNVERIFIED`, `EMR_BOOTSTRAP_ARGUMENT_LENGTH_LIMIT_UNVERIFIED`, `J11_NODE_RUNTIME_TOOLS_JAVA_AND_LOCALE_UNVERIFIED`, and `J11_POST_NODE_PRE_WORKLOAD_ELIGIBLE_HOST_GATE_PENDING`. The closed `P6_FULL_J11_INVENTORY_PENDING` and `P13_J11_CLI_AND_ARTIFACT_CHECKPOINT_PENDING` are removed: the P6 raw TSV request is CLOSED and the P13 freeze-5 checkpoint is owner-accepted.
- `config.j11Localization` holds the acceptance pins, the input declaration, the source TSV provenance, the derived destination, the exact launcher and artifact argv, the receipt prefix and pattern, the two readiness gates, encryption limits, and the retained limits. Its `hostReceipts` and `observedNodes` slots are always null. `io.runtimeAccess` now lists the one runtime receipt write (`j11LocalizationHostReceiptKeyPattern`, create-only, plus read-back) instead of the former global "no runtime write on receipts".
- Still OPEN before any live use: the staged PRODUCER inventory and its object versions, the artifact upload version, external packaging provenance, actual host readiness, node runtime tools and Java, the local bootstrap path, log delivery, capture transport, runtime and account verification, the backend, and the dated budget.

## Source versus account verification

| Fact | Source here | Verified against an account |
|---|---|---|
| Provider arguments | Cached v6.44.0 docs (see `DOCS-REFERENCES.md`) | No |
| `emr-7.14.0` availability and its Spark, Hadoop, and Java versions | Work order | No |
| m5.xlarge and emr-7.14.0 offered in the chosen us-east-2 AZ | Work order | No |
| `AmazonEMRServicePolicy_v2` content and tag rules | Provider doc and work order | No |
| Primary-to-service-access 9443 egress requirement | AWS EMR managed security groups page, cited by the work order | No |
| Spark event-log rename, S3A rename as copy plus delete, EMR S3A default, magic committer settings | Primary sources cited by the work order (see `DOCS-REFERENCES.md`) | No |
| `s3:if-none-match` condition key | Prior knowledge | No |
| AWS-owned EMR repository buckets | Prior knowledge | No |
| Trust condition support (EMR, Scheduler) | Prior knowledge | No |
| Lambda reserved concurrency of 1 fits the account limit | Not checked | No |
| Account, Region, state backend | Fictional preview only | No |
| EMR acceptance of a local `bootstrap_action.path` and of `/usr/bin/python3 -I -c` | Provider and CLI docs versus the EMR API page (conflicting) | No |
| Bootstrap argument length limit for the inline launcher | Not checked | No |
| `s3:ObjectCreationOperation` and `s3:if-none-match` in policy evaluation | AWS conditional-write enforcement page, cited by the work order | No |
| Node tools (Python 3.9+, AWS CLI with `--if-none-match`, IMDSv2, Java at bootstrap, `RENAME_NOREPLACE`) | Accepted P13 README section 12 | No |
| Launcher behavior | `checks/bootstrap_launcher_checks.py` with a fake AWS CLI (authored, not run by the author) | No |

## Pending producer inputs

- Declared by the user, not verified receipts: P6 source commit `5146619fcde560ecb019e084b67965331248c9fe` (Scala 2.12.18, Spark 3.5.8, Hadoop 3.4.2, Java 17) and JAR SHA-256 `88bd0e4b6e9f80fd016222dc980af6a5f180004e9a78a6db3d6ee95defab1fa2`. They belong in a later human-approved var-file (`source_commit`, `job_jar.sha256`) with the source digest, JAR bucket, key, and version. The preview keeps them null.
- Closed for BOOTSTRAP-02: the P6 raw TSV request (supplied, `d8c57225…6feb`) and the P13 freeze-5 checkpoint (owner-accepted). Their identities are bound in `local.j11_accepted` and `local.j11_source_tsv_provenance`.
- Still pending: the staged PRODUCER inventory, its object version, and its entries' object versions (P6 and P13, after an authorized upload); the artifact's object version after an authorized create-only upload; the explicit on-node Java and AWS CLI paths; source digest; the JAR object locator and version; the input manifest pin (J11 belongs to the input inventory); the watchdog ZIP package (P13); the frozen attempt intent (P13); the verified sweep acknowledgement (P13); the notification recipient and its bound confirmation (human); account, AZs, and bucket name (human); backend configuration and the state bucket (human); the permissions boundary decision (human); the collector principal (owner decision); the P13 reply on field names, ordering, and the collection contract.

## Offline check

The parent runs, from the repository root:

```text
python3 -I infra/emr-b2/checks/static_checks.py
```

Exit 0 means every structural check passes and every negative mutation is detected. Exit 1 means a failure, and exit 2 means a load error. Output lines start with `STATIC-CHECK`, `MUTATION`, or `STATIC-CHECKS`. HCL-02 added mutations M76-M98 and offline notification scenarios inside the `readiness` check. The scenarios exercise a Python mirror of the notification binding; the Terraform expression itself is tied to that mirror only by required sub-expressions, not evaluated.

LOG-CONTRACT-01 adds a 15th check, `evidence`, and mutations M99-M112 (112 in total). The check is text and structure only. It asserts that the declaration states each safeguard: per-step actual JAR receipts, explicit submitted AQE for both steps, separate config layers, the node-clock UNKNOWN rule, the required checkpoint listing, log finalization and coverage with watchdog precedence, the conditional event-log gate, the two-worker join, and null receipt slots in both the output and the example. It does not process receipts or interpret HCL.

BOOTSTRAP-02 changes the checker minimally:

- A 16th check, `j11`: the nullable `var.j11_localization` type and validation; the accepted pins and TSV provenance; the exact J11 locals, launcher argv, and P13 argv (each accepted remote flag once, no subcommand, no header-reserved flag); the exact single `bootstrap_action`; `file()` only on the owned launcher under `path.module`; the launcher source (Python 3.9 syntax, stdlib import allowlist, required fetch, timeout, descriptor, and exit-propagation text, forbidden shell, network, delete, and credential text, size bound); the launcher-checks source (no real AWS CLI path, P13 import, or P13 evidence path); the operator proposal's create-only artifact scope; the `j11Localization` contract and its example rendered for the preview; null host-receipt and node slots; the runtime-access exception; cost wording; doc citations; and 29 offline binding scenarios against a Python mirror of the J11 readiness expressions (tied to them only by required sub-expressions, not evaluated).
- `storage` checks the J11 delete, purge, and conditional-create bucket statements and that they never reach working, checkpoint, or EMR log keys. `iam` checks receipt-only node writes (create-only), the exact artifact read, and the inputs read that covers inventory and producer objects. `readiness`, `contract`, `evidence`, and `files` carry the new codes, gates, wiring, and files.
- Mutations: M100 and M101 are redefined (wiring reverted to false; bootstrap switched to an unversioned S3 path), and M113-M143 are added, 143 in total.

`checks/bootstrap_launcher_checks.py` exercises the launcher itself with a generated fake AWS CLI and an owned stub artifact that self-reads through `$0`:

```text
python3 -I infra/emr-b2/checks/bootstrap_launcher_checks.py --evidence-dir <existing absolute P12 evidence dir>
```

Cases: a valid exact-version fetch through the real `python3 -I -c` form (size, SHA-256, literal argv including shell metacharacters, `$0` self-read from `/proc/self/fd/<n>`, a single bounded `s3api get-object` with `--version-id`, `--expected-bucket-owner`, and `--region`); a fetch where the CLI returns no `VersionId`; transport failure; wrong version; wrong SHA-256 at the same size; wrong size; fetch timeout; nonzero artifact exit; usage refusals that run no fetch; and the verified descriptor still running the verified bytes after the path is replaced (with a control that a path reopen would run the replacement). Three mutation controls (skip the SHA-256 comparison, skip the response version check, drop the requested `--version-id`) must each be detected. Every fixture and log goes under a new directory inside `--evidence-dir`; the end-to-end case's own new `/var/tmp/scholarchain-b2-j11-launch.*` work directory is identified from the launcher's WORK marker and moved there. Exit 0 means all cases pass and all controls are detected, 1 a failure, 2 a setup error. The production launcher has no test hook; the in-process cases set the module's `WORK_PARENT` and `FETCH_TIMEOUT_S` attributes only.

The BOOTSTRAP-02 author ran neither checker, nor any other command. This sentence describes BOOTSTRAP-02 only; the Ohio successor's later local checker runs are described in the next section.

## Offline check (Ohio successor)

The Ohio successor in `ohio-candidate/` keeps the same checkers and runs from that directory:

```text
python3 -I -B checks/static_checks.py
python3 -I -B checks/bootstrap_launcher_checks.py --evidence-dir <existing absolute scratch dir>
```

It has 19 structural checks. The Ohio successor adds `shape` (vCPU total against the quota and a rounded placement of the driver/AM and executors from `local.yarn_site`), `intent_receipt` (whole-second UTC `t0_utc` and create-only watchdog receipt writes) and `contract_binding` (capacity gate, teardown coverage, root-volume fields and the root and YARN schema pins), and mutations M144-M171, 171 in total. Passing them is not a Terraform validation.
