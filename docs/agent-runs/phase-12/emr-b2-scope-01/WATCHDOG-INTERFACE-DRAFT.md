# P12/P13 watchdog boundary — working agreement draft

Status: PROPOSED, NOT IMPLEMENTED. Prepared while the constitutional path
grant awaits ratification. No resource or runtime behavior is established.

## Decisions already supplied by the owner
- Independent root infra/emr-b2 and separate state for the local candidate.
- Private subnet and temporary egress.
- P12 owns HCL/IAM and watchdog infrastructure; vector root unchanged.
- Local candidate remains unstaged. No backend bootstrap or AWS operations.

## Work-order split proposed to P13 (reply pending)
- P12: network/IAM, Lambda and Scheduler resources, artifact references and
  consumer-facing infrastructure outputs. No watchdog business logic.
- P13: packaged watchdog executable, intent and acknowledgement validation,
  UNKNOWN cluster/step reconciliation, receipts, collection and cleanup.
  P13 currently has audit scope only; this does not authorize its implementation.
- Terraform aws_emr_cluster is the proposed sole cluster creation path.
  P13 must not also create a cluster with RunJobFlow. An alternative needs an
  explicit architecture change; UNKNOWN Terraform create is not a retry license.
- Candidate external-step mode is proposed: keep-alive until AddJobFlowSteps,
  idle fallback and explicit terminate; no claim of terminate-after-last-step.

## Package interface proposed by P12, preserved in P13 coordination
S3 bucket/key/non-null immutable object version; base64 SHA-256 of exact ZIP;
pinned runtime and handler. Missing package, verified intent or guard
acknowledgement leaves cluster creation disabled and readiness NOT_READY.
No archive provider, inline placeholder logic or unverified JAR substitutes.
P13 must verify artifact bytes and observed deployed code identity later;
declaring a digest in HCL alone is not a runtime integrity check.

## Ordering under discussion
1. Deploy and verify watchdog infrastructure/artifact under a later approval.
2. Freeze immutable attempt intent binding account, Region, attemptId,
   input/config/artifact hashes, UTC t0/deadlines and approval reference.
3. Register/arm scheduled events referencing the intent locator/version/SHA.
4. Verify acknowledgement bound to that exact intent.
5. Persist CREATE_ATTEMPTED before the approved creation request.
6. On an uncertain create or step outcome, reconcile. Zero discovery matches
   remain UNKNOWN; they are not proof the provider created nothing.
7. Termination acknowledgement is not reclamation. Preserve resource IDs and
   verify cluster, EC2/EBS/ENI/NAT/EIP/support inventory before disarming.

AWS Scheduler timing and asynchronous termination do not establish a hard
billing cap. No runtime/handler/event schema is accepted as implemented until
P13 supplies its source-pinned executable and contract checkpoint.

## Dependency requests
P13 has been asked to confirm creation-owner/step-mode choices, the event and
acknowledgement field names, code writer, and focused offline tests.
P6 input/JAR/source inventories remain pending; the HCL may proceed independently
once the writer grant is effective, with all incomplete gates explicit.
