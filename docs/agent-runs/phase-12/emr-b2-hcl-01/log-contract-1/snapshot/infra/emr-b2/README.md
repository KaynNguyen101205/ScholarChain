# infra/emr-b2: independent EMR B2 root (local candidate)

Work order: WO-P12-EMR-B2-HCL-01, the focused repair WO-P12-EMR-B2-HCL-02 for review findings F1-F4, and WO-P12-EMR-B2-LOG-CONTRACT-01 (independent HCL and log evidence contract). Owner: `infra-engineer`.

## Status

- LOCAL CANDIDATE, UNSTAGED. The HCL-01 candidate received REQUEST_CHANGES (F1-F4). The completed HCL-02 repair is preserved as `docs/agent-runs/phase-12/emr-b2-hcl-01/completed-repair-1/snapshot/` (the parent reports its Linux checker at 14/14 checks and 98/98 mutations). LOG-CONTRACT-01 adds the evidence contract and the J11 blocker below. Neither is re-reviewed. Nothing here is approved for use.
- The cluster phase cannot be enabled. `J11_LOCALIZATION_NOT_WIRED` is an unconditional readiness blocker until a bounded bootstrap follow-up wires real J11 pin and binding checks (see "J11 bootstrap dependency").
- No Terraform command of any kind was run for this root: no `version`, `fmt`, `init`, `validate`, `plan`, `apply`, or `destroy`. No AWS, STS, or provider call was made. No `.terraform/` directory or `.terraform.lock.hcl` exists.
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
| `cluster.tf.json` | `aws_emr_cluster.b2`, the only cluster creation path |
| `outputs.tf.json` | `b2_infra_contract`, and the unattached `b2_operator_policy_proposed_json` and `b2_collector_policy_proposed_json` |
| `contract/` | Minimal versioned schema and a LOCAL_PREVIEW example contract |
| `examples/LOCAL_PREVIEW.tfvars.json` | Fictional, disabled inputs. Not a real var-file and not auto-loaded |
| `checks/static_checks.py` | Standard-library offline checker with negative mutations and notification scenarios |
| `DOCS-REFERENCES.md` | Provider v6.44.0 docs for every resource and field used, plus the HCL-02 primary sources |

## Lifecycle phases

| Phase | Toggle | Resources | Plan-time prerequisites | Cost note |
|---|---|---|---|---|
| 1 Foundation and support | `enable_foundation` | VPC, private subnets A and B, private route tables, S3 gateway endpoint, primary, core, and service-access security groups and their 16 standalone rules, bucket and its configuration, EMR service role, EC2 role and instance profile | `input_mode = APPROVED`, two distinct AZs in the Region | Bucket storage and requests only |
| 2 Temporary egress | `enable_temporary_egress` | IGW, egress subnet in the attempt AZ, EIP, zonal NAT, egress route table, private default route in the attempt AZ only | Foundation, APPROVED | NAT hourly and per-GB, EIP hourly |
| 3 Watchdog infrastructure | `enable_watchdog_infrastructure` | SNS topic, email subscription when a non-blank recipient is supplied, log group, watchdog and scheduler roles, Lambda, event invoke config, schedule group, error and throttle alarms | Foundation, APPROVED, pinned `watchdog_artifact` in the B2 bucket | Low |
| 4 Per-attempt arm | `enable_attempt_arm` | `rate(1 minute)` schedule bound to the intent, attempt-scoped watchdog policy, missing-invocation alarm | Watchdog infrastructure, bound `attempt_intent`, a non-blank recipient with a bound `notification_confirmation`, source, JAR, and input pins | Low |
| 5 Cluster | `enable_cluster` | Attempt-scoped instance S3 policy, `aws_emr_cluster.b2` | Zero readiness blockers, acknowledgement naming the declared function version, intent deadline not passed | 3 x c4.2xlarge On-Demand plus EMR fee and EBS |

Phases are separate toggles so each can be planned and reviewed alone. The intended order is 1, 2 and 3 (either order), then 4, then 5. Enabling several phases in one plan is not forbidden; ordering inside a plan comes from references and `depends_on`.

## Readiness

`local.readiness_checks` maps each blocker code to a condition. `b2_infra_contract.readiness` reports `NOT_READY` with the true codes, or `DECLARATION_READY` only when none is true. The codes are `INPUT_MODE_NOT_APPROVED`, the four `*_DISABLED` phase codes, `SOURCE_PIN_MISSING`, `JAR_PIN_MISSING`, `JAR_PIN_BINDING_MISMATCH`, `INPUT_PIN_MISSING`, `INPUT_PIN_BINDING_MISMATCH`, `J11_LOCALIZATION_NOT_WIRED`, `WATCHDOG_ARTIFACT_MISSING`, `WATCHDOG_ARTIFACT_BINDING_MISMATCH`, `ATTEMPT_INTENT_MISSING`, `ATTEMPT_INTENT_BINDING_MISMATCH`, `ATTEMPT_ACKNOWLEDGEMENT_MISSING`, `ATTEMPT_ACKNOWLEDGEMENT_BINDING_MISMATCH`, `NOTIFICATION_RECIPIENT_MISSING`, `NOTIFICATION_CONFIRMATION_MISSING`, and `NOTIFICATION_CONFIRMATION_BINDING_MISMATCH`.

- Every binding check fails closed: an unreadable or null field counts as a mismatch.
- The acknowledgement is a receipt object, not a flag. It must match the attempt, account, Region, intent key, version, and SHA-256, the watchdog package SHA-256, the schedule name, and a versioned receipt under `runs/<attemptId>/receipts/`. The cluster also requires it to name the declared published function version.
- `DECLARATION_READY` means only that the declared inputs are internally consistent. `externalGatesPending` lists what no declaration can prove, and `deploymentClaim`, `liveProtectionClaim`, and `watchdogSweepClaim` are always `NONE`.
- A plan with `enable_cluster = true` fails while any blocker remains. A plan with any phase toggle on fails in LOCAL_PREVIEW mode. The preview account `000000000000` also fails the provider's `allowed_account_ids` check against any real account.

### J11 bootstrap dependency (fail-closed blocker)

- `local.j11_localization_wired` is the literal `false`, and `J11_LOCALIZATION_NOT_WIRED` is `${!local.j11_localization_wired}`. It is always true in this draft, so readiness is always `NOT_READY`. The schema fixes `readiness.declarationReadiness` to `NOT_READY` and `evidenceContract.j11Bootstrap.j11LocalizationWired` to `false`.
- Why cluster enabling cannot proceed: at P6 source `5146619` the graph and R4 jobs read the resolution run from a local POSIX path that every eligible driver and executor host must see, and S3 is outside that reader (`docs/agent-runs/phase-12/emr-b2-hcl-01/P6-IO-SOURCE-EVIDENCE.json`, `ResolutionReader.scala` lines 42-46). So J11 must be localized on every eligible host before the workload starts. The actual P13 CLI and artifact checkpoint and the full P6 J11 inventory have not arrived yet. P13 source files exist, but they are not a frozen checkpoint. So this root declares no bootstrap action, bootstrap script pin, CLI flag, or host-receipt binding. A cluster created now could not run either step against verified J11 inputs. Both `aws_emr_cluster.b2` and the attempt-scoped instance policy carry the zero-blocker precondition, so phase 5 fails at plan time.
- The blocker honestly records incomplete implementation. It is not deployment proof and not a host receipt. Phases 1-4 may still be authored or planned separately under their own gates.
- Replacement: once the exact producer inputs arrive, a bounded bootstrap follow-up replaces this blocker with real pin and binding checks. Until then the checker rejects any `bootstrap_action` and any `true` value.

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
- Separation: one state object per environment, account, and Region, for example `scholarchain/<environment>/<account>/us-east-1/emr-b2/terraform.tfstate`. It never shares a key or prefix with the vector root. Only the `default` workspace is used.
- State locking uses the S3 lock file (`use_lockfile`), not DynamoDB.
- `.terraform.lock.hcl` does not exist yet. The first approved `terraform init` generates it. `infra-engineer` reviews it and keeps it in `infra/emr-b2/` as the owner of this path.
- Gates before any init: a human approves the state bucket (created outside this root), its versioning and retention, the state key, and the account and Region.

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

## IAM

- `scholarchain-b2-emr-service`: trust limited by `aws:SourceAccount` and `aws:SourceArn` for EMR in this account and Region. `AmazonEMRServicePolicy_v2` acts only on resources tagged `for-use-with-amazon-emr-managed-policies = true`, so the VPC, subnets, security groups, and cluster carry that tag. An inline policy grants `iam:PassRole` for the B2 instance role to EC2 only.
- `scholarchain-b2-emr-ec2` with an instance profile: read-only access to the AWS-owned EMR platform objects (pending verification), plus an attempt-scoped bucket policy created only with the cluster. It reads only pinned artifacts and this attempt's inputs; creates, reads, overwrites, and deletes only this attempt's `working/*` and `checkpoints/*` objects, including multipart abort and part listing; and appends to `emr-logs/` without delete. It has no write on retained `outputs/` or `spark-events/`, no `DeleteObjectVersion`, and bucket-level `ListBucketMultipartUploads` only (no prefix support is assumed). Read-only access to inputs and artifacts does not prove staging-publisher immutability, which is a separate gate.
- `scholarchain-b2-watchdog-lambda`: write its own logs, ListClusters and EC2 Describe on `*` (required by AWS), EMR reads on this account and Region, and SNS publish. When armed, it also gets this attempt's intent read, receipt write, and TerminateJobFlows only on a cluster tagged with this attempt and root. It has no RunJobFlow, PassRole, or EC2 delete or terminate.
- `scholarchain-b2-watchdog-scheduler`: trust limited to the B2 schedule group in this account. It may invoke only the watchdog.
- EC2 and Lambda trust carry no SourceAccount or SourceArn condition, because support was not confirmed from the cached documentation.
- No human principal is created. `b2_operator_policy_proposed_json` and `b2_collector_policy_proposed_json` are unattached proposals.
- Pending verification: account, trust conditions, permissions boundary (`iam_permissions_boundary_arn`), the live `AmazonEMRServicePolicy_v2` content, and current Service Authorization Reference resource and condition support for every action.

## Cluster

- us-east-1, `emr-7.14.0`, Hadoop and Spark. One primary and two core `c4.2xlarge` On-Demand nodes. No task nodes, Spot, or scaling.
- Step concurrency 1, termination protection off, keep-alive on for P13 steps, idle auto-termination at 300 s. No steps are declared, and `ignore_changes = [step]` keeps externally added steps from forcing replacement.
- Each node gets one 64 GiB gp3 data volume at 3000 IOPS and 125 MiB/s. The root volume is 32 GiB. Provider v6.44.0, per the cached doc, exposes only `ebs_root_volume_size`, so the requested gp3 type, 3000 IOPS, and 125 MiB/s for the root are not declared and must be observed. EBS account defaults are untouched. Real allocation and encryption are runtime gates.
- Closure: P13 terminates explicitly after completion. After any natural or external termination, a later plan may propose creating a new cluster. Set `enable_cluster = false` and require a plan with zero cluster creates before any later apply. The cluster precondition also fails once the intent's t0 + 55 min has passed.

## Spark (proposed)

`spark-defaults` (intended config only; per-step submitted settings are a separate P13 receipt, and runtime-effective values stay `UNKNOWN` until observed): YARN cluster mode; 2 executors with 2 cores and 6g plus 1024m overhead each; driver 2g plus 512m overhead and 1 core; dynamic allocation, AQE, and off-heap all false; 8 shuffle partitions and default parallelism; event logs to the working prefix over `s3a` with rolling off; the magic commit protocol flag; `marksuccessfuljobs=true`. The `spark` classification sets `maximizeResourceAllocation = false`, and `core-site` carries the S3A committer settings. Steps may override these. The actual NodeManager memory and vcores, and executor placement on two hosts, are runtime gates.

## Contract for P13

`b2_infra_contract` (`b2-infra-contract/v1-draft`) is distinct from `p13_targets`, which this root does not define. The P13 baseline does not support this root yet.

- `config` holds declared values. Every ID or ARN in it comes from a resource attribute or a declared input and is null when not declared. None is constructed from names. It includes `workingOutputsPrefix` and `workingSparkEventsPrefix` next to the retained `outputsPrefix` and `sparkEventsPrefix`, plus the `io`, `collection`, and `costDelta` sections described above and the `notificationAcknowledgement` projection.
- `observed` (cluster, step, application, EC2, EBS, NAT, EIP IDs, deployed code SHA, receipt IDs) is always null here. Only P13 observation receipts fill it, and Terraform state is not one.
- `readiness` holds the blockers (always including `J11_LOCALIZATION_NOT_WIRED` in this draft), external gates, and fixed `NONE` claims. The external gates include `P6_IO_RUNTIME_VERIFICATION_PENDING` and `P13_COLLECTION_PUBLICATION_IMPLEMENTATION_PENDING`, plus the LOG-CONTRACT-01 additions `P6_FULL_J11_INVENTORY_PENDING`, `P13_J11_CLI_AND_ARTIFACT_CHECKPOINT_PENDING`, `P13_CAPTURE_TRANSPORT_PENDING`, `P13_PER_STEP_SUBMIT_JAR_CONFIG_AND_ARGV_RECEIPTS_PENDING`, `P13_PER_NODE_CLOCK_RECEIPTS_PENDING`, `P13_GRAPH_CHECKPOINT_INVENTORY_PENDING`, `LOG_FINALIZATION_AGGREGATION_AND_DELIVERY_COMPLETION_UNPROVEN`, `TWO_DISTINCT_WORKER_SUCCESSFUL_TASK_JOIN_PENDING`, `P15_FRESH_EVIDENCE_ASSESSMENT_PENDING`, and `HUMAN_DATED_BUDGET_APPROVAL`.
- Still OPEN before any live use: capture transport, verifiable log-delivery completion, runtime and account verification, J11 readiness, the backend, and the dated budget.

## Source versus account verification

| Fact | Source here | Verified against an account |
|---|---|---|
| Provider arguments | Cached v6.44.0 docs (see `DOCS-REFERENCES.md`) | No |
| `emr-7.14.0` availability and its Spark, Hadoop, and Java versions | Work order | No |
| c4.2xlarge offered for emr-7.14.0 in the chosen AZ | Work order | No |
| `AmazonEMRServicePolicy_v2` content and tag rules | Provider doc and work order | No |
| Primary-to-service-access 9443 egress requirement | AWS EMR managed security groups page, cited by the work order | No |
| Spark event-log rename, S3A rename as copy plus delete, EMR S3A default, magic committer settings | Primary sources cited by the work order (see `DOCS-REFERENCES.md`) | No |
| `s3:if-none-match` condition key | Prior knowledge | No |
| AWS-owned EMR repository buckets | Prior knowledge | No |
| Trust condition support (EMR, Scheduler) | Prior knowledge | No |
| Lambda reserved concurrency of 1 fits the account limit | Not checked | No |
| Account, Region, state backend | Fictional preview only | No |

## Pending producer inputs

- Declared by the user, not verified receipts: P6 source commit `5146619fcde560ecb019e084b67965331248c9fe` (Scala 2.12.18, Spark 3.5.8, Hadoop 3.4.2, Java 17) and JAR SHA-256 `88bd0e4b6e9f80fd016222dc980af6a5f180004e9a78a6db3d6ee95defab1fa2`. They belong in a later human-approved var-file (`source_commit`, `job_jar.sha256`) with the source digest, JAR bucket, key, and version. The preview keeps them null.
- Still pending: the actual P13 CLI and artifact checkpoint and the full P6 J11 inventory (both needed before any bootstrap wiring; see "J11 bootstrap dependency"); source digest; the JAR object locator and version; the input manifest pin (J11 belongs to the input inventory); the watchdog ZIP package (P13); the frozen attempt intent (P13); the verified sweep acknowledgement (P13); the notification recipient and its bound confirmation (human); account, AZs, and bucket name (human); backend configuration and the state bucket (human); the permissions boundary decision (human); the collector principal (owner decision); the P13 reply on field names, ordering, and the collection contract.

## Offline check

The parent runs, from the repository root:

```text
python3 -I infra/emr-b2/checks/static_checks.py
```

Exit 0 means every structural check passes and every negative mutation is detected. Exit 1 means a failure, and exit 2 means a load error. Output lines start with `STATIC-CHECK`, `MUTATION`, or `STATIC-CHECKS`. HCL-02 added mutations M76-M98 and offline notification scenarios inside the `readiness` check. The scenarios exercise a Python mirror of the notification binding; the Terraform expression itself is tied to that mirror only by required sub-expressions, not evaluated.

LOG-CONTRACT-01 adds a 15th check, `evidence`, and mutations M99-M112 (112 in total). The check is text and structure only. It asserts that the declaration states each safeguard: the J11 blocker and no bootstrap action, per-step actual JAR receipts, explicit submitted AQE for both steps, separate config layers, the node-clock UNKNOWN rule, the required checkpoint listing, log finalization and coverage with watchdog precedence, the conditional event-log gate, the two-worker join, and null receipt slots in both the output and the example. It does not process receipts or interpret HCL. The `readiness` mirror now also requires `J11_LOCALIZATION_NOT_WIRED`. The author did not run the checker.
