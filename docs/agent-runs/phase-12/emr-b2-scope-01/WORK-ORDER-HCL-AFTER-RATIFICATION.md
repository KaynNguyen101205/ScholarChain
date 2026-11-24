WO-P12-EMR-B2-HCL-01 — Local implementation after scope ratification
Recommended Claude Code model: Opus
Effort: High
Status: NOT DISPATCHED — WAIT FOR RATIFICATION AND REQUIRED SESSION RESTART

Use an ordinary orchestrator session and delegate implementation to
infra-engineer. Do not start the main session with --agent. A separate
read-only code-reviewer must review the frozen candidate.

Authority and preconditions
- The owner approved an independent root/state at infra/emr-b2, private
  subnet and temporary egress, HCL/IAM/watchdog infrastructure, focused
  offline checks, and independent review. Keep candidate unstaged.
- This order becomes dispatchable only after the exact constitutional
  proposal in emr-b2-scope-01 is human-ratified, applied and verified,
  and the relevant Claude session has been restarted.
- Verify branch/HEAD, index, tracked changes and unrelated untracked
  inventory before editing. The expected previous P12 source is
  e5dfa8458ea9fe54e6eecd14130eadbb9590390b.
- Keep infra/terraform and its accepted manifest byte-identical.
- Read CLAUDE.md, docs/agents.md and the ratified infra-engineer role.
- Do not edit constitutional files in this order.

Deliver only the concrete B2 infrastructure candidate
1. Author under infra/emr-b2 only. Pin hashicorp/aws = 6.44.0 and core
   ~> 1.11.1. Cite versioned provider documentation for used resources.
   Design separate state without provisioning a state bucket or running init.
   State/bootstrap inputs must be explicit and not imply existing resources.
   Do not introduce extra providers solely to package watchdog code.

2. Dedicated private network with foundation across two AZs; the bounded
   cluster runs in one AZ. Temporary same-AZ NAT/EIP and S3 gateway endpoint,
   SGs for primary/core/service access. No public worker IP or SSH ingress.
   Keep routing and IAM scoped and explain EMR-managed rule behavior.
   Do not silently adopt an existing VPC or paid endpoint.

3. EMR candidate: us-east-1, emr-7.14.0, one primary plus two core
   c4.2xlarge On-Demand, fixed capacity, no task/Spot/scaling group.
   Explicit 32-GiB gp3 root and 64-GiB gp3 data per node, baseline IOPS
   and throughput. Account availability, actual volume allocation and
   encryption remain future verification gates, not assumptions of success.

4. Proposed Spark baseline: YARN cluster mode, two fixed executors,
   2 cores and 6g heap + 1024-MiB overhead each; driver 2g +512-MiB,
   1 core; dynamic allocation/AQE/off-heap disabled; partitions 8 subject
   to the P6 executable contract. Require real YARN resource verification
   and task evidence on two worker hosts later.

5. Dedicated encrypted/private artifact/evidence S3 scopes:
   artifacts/<sourceDigest>/ and runs/<attemptId>/{inputs,outputs,
   checkpoints,spark-events,emr-logs,control,receipts}/.
   Preserve evidence independently of compute cleanup. No automatic evidence
   deletion after the seven-day cost-estimate assumption.
   Cluster and usual operator roles must not delete retained evidence or
   mutate vector targets, bindings or publication pointers.

6. P12 owns Lambda/Scheduler infrastructure/IAM only. Use P13's agreed
   executable artifact interface: S3 bucket/key/immutable object version,
   base64 SHA-256 of exact ZIP, pinned runtime and handler.
   Do not substitute archive_file, inline business logic or a fake handler.
   Refer to WATCHDOG-INTERFACE-DRAFT.md and obtain the latest P13 reply.
   Clearly separate infrastructure readiness, immutable intent, per-attempt
   arming, acknowledgement and CREATE_ATTEMPTED. No dependency from watchdog
   infrastructure to the cluster it must guard.
   Missing artifact/intent/acknowledgement/P6 inputs must leave cluster
   creation disabled and consumer readiness NOT_READY. HCL declarations
   alone do not prove guard execution, ownership, budget or resource continuity.
   Named future principals and tag-scoped rights require actual account review.

7. One cluster creation owner must be explicit: the Terraform resource,
   executed later by deploy-engineer under an approved saved plan. Do not
   also authorize P13 RunJobFlow creation. UNKNOWN create and step outcomes
   require reconciliation, never automatic duplicate submission.
   Resolve external-step versus at-creation mode with P13; no placeholder
   JAR/argv and no misleading auto-terminate-after-last-step claim.
   Keep idle termination and independent deadline enforcement distinct.
   Terminate acknowledgement does not prove reclamation of EC2/EBS/NAT/EIP.

8. Export a versioned P13-facing contract distinct from vector p13_targets.
   Separate declared configuration from observed post-create receipts.
   Include identity/source/config, network/roles/S3 scopes, capacity,
   watchdog references and readiness blockers, deadlines, cleanup allowlist
   and retained-resource inventory. Do not invent account IDs or actual
   resources. Fictional examples must be visibly LOCAL_PREVIEW.

Offline verification and checkpoint
- Formatting and meaningful offline checks of input validation, resource
  bounds, deterministic mappings, IAM action/resource scopes and P13 output
  shapes. No tests that simply mirror strings in the implementation.
- If using Terraform console, isolate provider-free variables/locals in a
  temporary directory, suppress credential/config inheritance and checkpoint
  requests, and do not initialize a backend or provider.
- Do not run init, provider-backed validate, plan, apply, AWS/STS, network
  probes against an account, installs or runtime workload. Label these pending.
- Freeze candidate paths and SHA-256 inventory; give an independent reviewer
  the exact bytes and observed check logs. Repair only correctness/security/
  integration blockers; no generic expansion or LOW cleanup for its own sake.
- Final checkpoint: base revision, candidate/evidence pins, actual check
  results, review verdict, P13-readable fields, accepted/proposed ownership
  boundary, cost assumptions and exact pre-live prerequisites.
- No staging, commit, merge, push, state bootstrap, cloud resources or spending.
