You are a NEW P12 Claude orchestrator session after the ratified path grant.
The previous P12 author process is confirmed exited and wrote NO HCL.
Start a fresh infra-engineer child directly using Agent. There is one writer.

IMPORTANT: Grep repeatedly timed out on tiny local docs and is DISABLED.
Use Read only on the exact cached version6.44.0 resource documents under
docs/agent-runs/phase-12/emr-b2-hcl-01/provider-docs-v6.44.0/. Do not repeat
broad inventory or unrelated phase memory searches. No prior session
continuation is required. Proceed to the concrete local candidate promptly.
All existing authority, prohibitions, source pins and required outputs follow:

WO-P12-EMR-B2-HCL-01 — Independent EMR root, local candidate
Model: Opus
Effort: High
Status: AUTHORIZED LOCAL AUTHORING, UNSTAGED
All progress, reports and work-order responses must be in English.

You are a NEW ordinary Claude orchestrator session. Use the Agent tool to
delegate implementation to the actual infra-engineer subagent. Do not run
as a main session with --agent. Do not delegate review yet; parent Codex
will freeze the candidate, run its offline checks and arrange independent
code-reviewer review.

RATIFICATION IS COMPLETE
The human approved and factory-engineer applied exactly proposal.patch
SHA256 879045a9fffa906d535f3997c945c7bbfc07b923a66c481330f20bb66fec32bd.
The active docs/agents.md and guard now include infra/emr-b2/**.
Parent verified all five after hashes and active simulated Write/Edit
allow in infra/emr-b2 and deny in infra/emr-b2-other. This new Claude
session satisfies the required restart. No new constitutional edit.

Pre-state supplied by parent:
root /home/namkhanh/ScholarChain; branch phase-12-terraform-local;
HEAD e5dfa8458ea9fe54e6eecd14130eadbb9590390b.
Index empty; exactly five ratified constitutional tracked modifications.
795 unrelated original untracked paths preserved, plus parent evidence.
Read docs/agent-runs/phase-12/emr-b2-hcl-01/PRE-STATE.json.
Do not modify the vector root infra/terraform, scripts, other phases,
controlled files, Git state, secrets, private labels, real var-files.

WRITE SCOPE
Only /home/namkhanh/ScholarChain/infra/emr-b2/**.
Parent owns evidence in docs/agent-runs/phase-12/emr-b2-hcl-01/**.
Use Write/Edit tools, not Bash writes. Read source instructions and the
ratified infra-engineer role before editing. No sibling-root edits.

CRITICAL EXECUTION LIMIT
No Terraform executable at all: no version/fmt/console/init/validate/plan/
apply/destroy. No AWS/STS, account/provider calls, installs, builds of other
phases, cloud resources, staging/commit/merge/push, or spending.
Bash is unavailable. You author files and a standard-library Python
offline checker; the parent runs it. Do not claim checks you did not run.

FORMAT CHOICE FOR OFFLINE CHECKABILITY
Use Terraform JSON syntax (*.tf.json), the officially supported JSON
representation of Terraform configuration (HCL JSON).
https://developer.hashicorp.com/terraform/language/syntax/json
No generator framework or new dependency/provider. JSON can be parsed with
Python stdlib without executing Terraform. Keep expressions simple and
explicit; no custom expression interpreter. Clearly report that JSON
syntax/static checks do not validate Terraform/provider semantics.

CONCRETE B2 CANDIDATE
1. An independent root at infra/emr-b2; aws exactly6.44.0/core~>1.11.1.
   Use a partial S3 backend declaration requiring later approved external
   backend configuration. Do not create state infrastructure; document
   environment/account/Region/state key separation, default workspace,
   lock-file ownership and bootstrap/retention gates. No backend credentials.
   Do not create .terraform.lock.hcl or .terraform/. No silent local-state
   fallback or shared vector state/root/module dependency.

2. All create/arm/cluster toggles must default disabled. Keep phases
   understandable: foundation/support, temporary egress, watchdog
   infrastructure, per-attempt arm, cluster. Require relevant prerequisites
   before a cluster can be declared enabled; missing JAR/input/ZIP/intent/ack
   stays NOT_READY. Do not invent actual resources or source pins.
   HCL declared booleans/digests are not proof of cloud enforcement or
   a successful watchdog sweep; a later P13 live gate remains mandatory.

3. Dedicated VPC foundation across two explicit AZ inputs, private subnet
   placement for EMR (one selected AZ per attempt), temporary same-AZ
   NAT/EIP/route and S3 gateway endpoint. No public EMR IP/SSH ingress,
   no paid interface endpoints or new KMS key. SGs for primary/core/service
   access and necessary EMR traffic; explain EMR-managed rule mutation.
   Minimize egress to required protocols without pretending NAT restricts
   destinations. No accidental ENI/SG dependency cycle.

4. Dedicated S3 bucket with encryption/public blocking/versioning and
   retention independent of compute cleanup, force_destroy=false.
   Prefixes artifacts/<sourceDigest>/ and runs/<attemptId>/{inputs,outputs,
   checkpoints,spark-events,emr-logs,control,receipts}/.
   Require HTTPS; cluster/operator must not delete retained evidence.
   Do not alter existing semantic-context/binding policies.
   Seven-day cost retention is an estimate, NOT automatic deletion authority.

5. IAM: dedicated EMR service role (document/tag requirements of
   AmazonEMRServicePolicy_v2 if used), EC2 instance role/profile with
   resource/prefix-scoped S3, Scheduler invoke role, Lambda watchdog role.
   Trust SourceAccount/SourceArn where supported; no tools or identity
   grants to the existing vector roles. No S3 Vectors privileges.
   Discovery ListClusters/EC2 Describe need Resource=* where AWS requires;
   restrict mutation TerminateJobFlows by account/Region/run tags and
   cluster ARN. Do not grant watchdog RunJobFlow/PassRole/EC2 delete.
   Export a minimally scoped future operator/staging/termination policy
   rather than inventing a human principal. Note account/trust/boundary
   verification remains pending. Use current SAR-supported actions/resources.

6. aws_emr_cluster is the sole cluster creation path in this proposal.
   us-east-1/emr-7.14.0, one primary+two core c4.2xlarge On-Demand,
   fixed no task/Spot/scaling, step concurrency1, termination protection
   false, keepalive true for externally added P13 steps; idle300s fallback.
   Do not include JAR placeholder steps. P13 must explicitly terminate
   after completion and reconcile UNKNOWN creation/step outcomes rather
   than calling create again. Terraform may propose recreation after
   external/natural termination; document closure before later apply.
   Explicit 32GiB gp3 root+64GiB gp3 data/node,3000IOPS/125MiB/s;
   verify real allocation/encryption later. Do not change EBS account defaults.
   Spark proposed: YARN cluster,2executors,2cores,6g+1024MiB each;
   driver2g+512MiB/1core; dynamic allocation/AQE/offheap false;8partitions.
   Actual NM memory/vcores and tasks on two hosts remain runtime gates.

7. Watchdog infrastructure is independent of the guarded cluster:
   Lambda outside VPC,256MiB/x86, bounded timeout/concurrency; Scheduler
   rate(1minute), flexible windowOFF, retry limits; no hard end date
   that disarms before reclamation. CloudWatch logs and errors/missing
   invocation alarms; notification SNS/recipient confirmation gate.
   Executable logic belongs to proposed P13 scope, NOT implemented here.
   Required package interface: S3 bucket/key/non-null immutable version,
   base64 SHA-256 of exact ZIP bytes, pinned runtime and handler.
   Use no archive provider, fake code or inline watchdog business logic.
   Artifact is optional/null for local authoring but unavailable artifact
   must not produce an apparently ready/enabled cluster.
   Preserve intent→attempt arm→verified acknowledgement→CREATE_ATTEMPTED
   ordering. Scheduler event must bind exact intent locator/version/SHA
   and attempt/account/Region; acknowledgement must match artifact+intent,
   not be just an arbitrary true flag. All actual evidence remains P13 pending.
   Infrastructure outputs may describe declaration readiness only, never
   claim deployment/live protection. Start termination at minute55 toward
   minute60 objective, not a guaranteed billing cap. Preserve all receipt
   IDs and independent human fallback requirements.

8. P13-facing versioned b2_infra_contract output distinct from p13_targets.
   Align field names with minimum consumer mapping already in chat/evidence:
   accountId,region,attemptId,releaseLabel,sourceCommit/sourceDigest,
   input/JAR pins (nullable),bucketName,artifactsPrefix,runsPrefix,
   outputsPrefix,sparkEventsPrefix,emrLogsPrefix/logUri,kmsKeyRef(null for
   SSE-S3),subnetId,securityGroupIds,serviceRoleArn,instanceProfileArn,
   capacity,EBS,Spark config,watchdog artifact/schedule/function references,
   notification acknowledgement,deadlines,cleanup allowlist,retained
   resources and explicit readiness blockers.
   Separate CONFIG from OBSERVED actual cluster/step/application/EC2/EBS IDs;
   null until actually observed. Do not invent IDs/ARNs from a synthetic
   preview or make P13 baseline appear to support this new root already.
   Read WATCHDOG-INTERFACE-DRAFT.md in prior scope evidence, mark proposed
   P13 ordering/schema vs agreed owner decisions. P13 actual reply pending.

OFFLINE DELIVERABLES
- README with exact local-only status, lifecycle/resource inventory,
  source-vs-account verification and no Terraform runs claimed.
- Minimal versioned schema or example contract and clearly fictional
  disabled LOCAL_PREVIEW inputs; no secrets/real var-file.
- checks/static_checks.py (stdlib only). Parse actual *.tf.json/config
  and embedded IAM documents; validate dependency references/scopes,
  no-public-ingress/no-vector-dependency/bounds, toggles and required
  declarations, P13 field contract and negative fixture mutations that
  expose broken safeguards. Test behavior/security-relevant invariants,
  not only substring checks. Do NOT write an HCL interpreter.
  The parent will run the script; provide a deterministic exit code.
- Version-specific docs list for all used resources/fields, with cited
  GitHub v6.44.0 provider docs URLs. Public doc knowledge is input; no
  account or provider execution.
- Keep scope small and B2-specific; do not add generic platform abstractions.
- Do not generate final inventory until parent freeze; report files written,
  assumptions, concrete pending producer inputs and next review gate.

References already checked by parent:
https://raw.githubusercontent.com/hashicorp/terraform-provider-aws/v6.44.0/website/docs/r/emr_cluster.html.markdown
https://raw.githubusercontent.com/hashicorp/terraform-provider-aws/v6.44.0/website/docs/r/scheduler_schedule.html.markdown
https://raw.githubusercontent.com/hashicorp/terraform-provider-aws/v6.44.0/website/docs/r/lambda_function.html.markdown
https://docs.aws.amazon.com/emr/latest/ManagementGuide/emr-iam-role.html
https://docs.aws.amazon.com/emr/latest/ManagementGuide/emr-data-encryption-options.html
Source assignment a139f4a5bbd1a4b434bc017454526fd2482836a4 P6L1328–1348,
P12L1748–1871; original P12 vector e5dfa8458ea9fe54e6eecd14130eadbb9590390b.
P6 baseline5146619fcde560ecb019e084b67965331248c9fe: runtime ledger matches
Spark3.5.8/Scala2.12.18/Hadoop3.4.2/Java17; frozen cloud executable/input
closure and later uncommitted slices remain pending.
