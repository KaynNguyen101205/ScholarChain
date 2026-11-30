# Runbook: local reproduction and future operational evidence

Local W01 release candidate. This document is preparation, not an execution order. No final release commit, deployment or fresh-clone pass is claimed. It links the existing runnable proposals rather than copying them into a second command source.

## 1. Select the procedure and its scope

| Procedure | Authoritative local documentation | Status |
|---|---|---|
| Bounded r2 CLI-spec replay | [README v3](reproducing-agentic-workflow.md), SHA `903fb4103ee4a4546f46d7540810ff347beb3162cd4974545db251a86ce892a5` | P1-R4 APPROVED; P1 reports bash syntax check exit 0. Fresh clone/build/replay still UNTESTED. |
| Packaged J01/J07/J08 public-sample run | [Retained r2 sample draft](../README.md) | Historical matching composition passed local smoke. Requires application JAR and six ordered Provided JARs; clean-install acquisition untested. |
| Integrated graph / R4 | [Data lineage](data-lineage.md) | Historical b22/4e2 local runs exist; a new run requires matched J09/J11 inputs and its own completion/receipt. Not supplied by the XML sample alone. |
| Deployed request or cloud experiment | [Architecture](architecture.md) and [service limits](service-limits.md) | Selected executable/configuration, approval and runtime evidence incomplete. No executable deployment procedure is asserted here. |

The concrete r2 reference is `987949fc7e7ef386b731359d0007ed3d64398bfe` on `hadoop-runner-r2-local`. It is not a whole-project release. Authorized access to a private checkout differs from the course's final public anonymous-clone requirement. Do not embed credentials in a URL, command record or log.

## 2. Before an authorized local replay

1. Identify the exact commit and clean, separate destination; verify access and permitted input/read boundaries, including history, untracked/ignored files and symlinks. Do not read private ER/P16/gold to resolve an uncertainty.
2. Retain the original order, source/spec pins and initial tree status. Do not manufacture an old approval or Git history for Snapshot G.
3. Use Linux/WSL Bash, Git, Python 3, shell utilities, JDK 17 and the declared sbt toolchain. README v3 selects JAVA_HOME explicitly, checks matching java/javap and runs `checkJdk`/`checkVersionMirrors` before the focused test. These commands remain proposed fresh-clone steps.
4. Check capacity and the shared execution slot before any heavy work. No second executor should repeat an existing invocation.
5. Allocate an evidence directory outside the checkout before clone/preflight. Follow v3's retained cwd, expanded argv, start/end times, stdout/stderr, exit status and inventory handling. Do not dump credentials or the environment wholesale.

## 3. Local expected observations and stop conditions

For the focused replay, the matching historical `DblpLocalMainSpec` composition had 11 successful tests, zero failures and zero cancellations. The spec injects the runner function; it is not the real Hadoop driver smoke. Check the suite summary as well as exit code; zero tests with exit 0 is not evidence of the expected exercise.

The separate packaged sample smoke used 3,513-byte `dblp-real-prefix-subset-v2`, SHA `93917f5d48e8355e7e6448ccaf649a227d14e0a7630dffb0053d4466094bc2a4`, `REAL_RESERIALIZED`, snapshot `2026-10-03`, and a fresh run ID/output path. Retained positive evidence says SUCCEEDED/COMMITTED, 10 teams and 38 pairs; six invalid-argument controls exited 2. Preserve the documented SLF4J no-operation logger limitation. Never reuse the historical run directory or present retained outputs as newly generated.

| Condition | Required handling |
|---|---|
| Access, source pin, JDK or dependency/preflight failure | Stop; retain actual log/exit. Do not switch revision or use another person's credentials. |
| Focused test failure, unexpected count or post-run pin mismatch | Preserve failure and tree state; return to the owning phase. No automatic retry/full gate or synthetic test marker. |
| Missing role, binding, completion, input receipt or unknown count | Keep UNKNOWN/BLOCKED. An absent artifact is not a verified empty table. |
| Build already active or slot reserved | Wait through existing coordination; do not start another JVM job. |
| Ambiguous remote submission outcome | Preserve request identity and observations; do not automatically resubmit. A recovery decision needs authoritative state and its own scope. |

The last row is a future operational constraint; no remote submission was exercised in this documentation task.

## 4. Evidence package after a permitted run

Retain the exact command and working directory, tool versions, input inventory, source/revision/configuration pins, timestamps and exit receipt. Keep test failures, cancellations and skips distinct. Record output paths and SHA-256 values, then compare only to the claimed result from that same run. Preserve pre/post source pins and final tree status.

The r2 evidence root is `/home/namkhanh/ScholarChain-p13-evidence/2026-11-19-hadoop-runner-r2/`; inventory SHA `43fe9113c5a7a32f7f0ccd9bb45f9d929c862230152ae8cf08a2f184c2625b4f`. Its application JAR SHA supplied by HQ is `b7d85a5bf74d18e476fe66e55639e995a26da6ee437a38e73db6e805f4ab7337`. Those receipts concern the earlier tested composition, subsequently committed; they are not postcommit execution evidence.

Have the owning producer confirm technical interpretation and an independent reviewer assess exact bytes and receipts. A review APPROVE, owner acceptance, commit and publication are four separate events. Store any eventual new approval with its exact scope.

## 5. First cloud attempt: prerequisites, not runnable commands

P12 owns infrastructure/configuration; P13 owns packaging and orchestration evidence; P14 maps request/readiness observations; P15 tracks experiment and gross-cost accounting. The approved operator and state owner must be named in the selected attempt. Local preparation does not authorize account changes or paid execution.

Before provisioning/submission, the attempt needs: selected package/JAR/image and argv; real input and binding closure; account/region and resource identifiers; approved budget and current gross usage; readiness/watchdog contract with independent clock evidence; explicit submit/terminate/recovery authority; and emergency termination access. Any missing item remains UNVERIFIED/HOLD. No account-specific IDs or executable AWS commands are invented here.

Retained ACK verifier evidence is P13 `010-ack-freeze-2-cr-ack-2-approve-and-g-ack-matrix.md`, SHA `0e53735d295418164da33ced80631ff9703b4d67e3c92162196081a8c4aa471a`, under `/home/namkhanh/ScholarChain-p13-evidence/2026-11-20-ack-verifier/`. Freeze-2 manifest `ab2001e06a9742e3a89992eef1e51eaadcc69824a431a26c5d730ae0ef228f37` pins 66 files according to the retained handoff. CR-ACK-2 APPROVE follows freeze-1 change requests. Offline coverage addresses G-ACK 3/4/5/7 for supplied bytes; 1/2/6 partly require operator evidence, and 8 is operator-only. Caller-supplied evaluation time is not proof of real-clock freshness or deployed readiness.

The first service request must retain R0 target/composition, R1 request/trace, R2 admission/deadline, R3 authority/attempts and R4 answer/finalize/release evidence, as detailed in service-limits.md. A successful request alone cannot prove the ReferenceMismatch branch, replay safety or durable restart.

## 6. Teardown and residual liabilities

This is an evidence checklist for a future authorized operator, not a claim that resources exist or were removed. Capture actual resource IDs and ownership/tag coverage before teardown; preserve UNKNOWN when incomplete.

| Resource/evidence | Observation needed | Coordinating owner |
|---|---|---|
| EMR steps and cluster | Submit identity, step/app mapping, termination request and terminal observations | P13/P12 |
| EC2, EBS, ENIs | Instance/volume/interface IDs, lifecycle state, retained or orphaned resources | P12/P13 |
| NAT and EIP/public IPv4 | Allocation IDs, deletion/release observations and billing duration | P12/P15 |
| Logs, buckets and alarms | Retention policy, retained bytes/resources and ongoing charges | P12/P13/P15 |
| Experiment ledger | Gross AWS plus external API charges, delayed billing and unresolved liabilities | P15/owner |

TERMINATED does not by itself establish RECLAIMED or zero cost. Stop unnecessary resources after each approved experiment, but do not extend a watchdog deadline merely to collect logs. Partial-hour billing and retained storage may outlive cluster runtime; record actual usage rather than replacing it with a planning estimate.

## 7. Outstanding operational artifacts

Missing or unverified for a release: final composition and public access; clean-clone receipt; practical dependency/bootstrap verification; actual service/cloud configuration and bindings; live readiness/clock and submit evidence; deployed request, resource teardown and cost receipts. Existing static script inventories or synthetic ACK outputs do not fill these gaps. Gross remaining budget is unknown in this runbook.

P17 owns this documentation candidate; P2/P11 receive the existing README recipe for later authorized verification. Module repairs stay with their existing owners. No new writer, build, clone, grader, protected-data read, cloud action, publication or release integration was performed to prepare this file.

## Portable candidate scope

Historical hashes identify source artifacts, not this relocated successor. External evidence locators are provenance references, not bundled runnable inputs. See [candidate provenance](candidate-provenance.md) for current reporting deltas and pending release verification.

## Cleanup of the Ohio demo stores (performed 2026-11-29 and 2026-11-30)

Cleanup performed 2026-11-29 to 2026-11-30, owner-typed from saved destroy plans after reading each plan: inventory before ([docs/evidence/ohio-inventory-before-cleanup-20261129.txt](evidence/ohio-inventory-before-cleanup-20261129.txt), 0 compute, stores of runs 06, 30, 34, 37 and 39 present); stores of runs 30 and 34 destroyed ([docs/evidence/ohio-cleanup-stores-30-34-20261129.txt](evidence/ohio-cleanup-stores-30-34-20261129.txt), 4 resources each); stores of runs 37 and 39 destroyed in the demonstration video (their Terraform output was not pasted to the orchestrator, so the only evidence of that destroy is the inventory after); inventory after ([docs/evidence/ohio-inventory-after-cleanup-20261130.txt](evidence/ohio-inventory-after-cleanup-20261130.txt): 0 EMR clusters, 0 NAT gateways, 0 Elastic IPs, 0 graphs, 0 ECS or OpenSearch). `scripts/cleanup.sh` was not used: it only previews and contains no delete command.

Retained on purpose (inventory of 2026-11-30T00:19Z): the store of run 06 (one DynamoDB table and one S3 Vectors bucket; it has no Terraform root on disk, so it cannot be removed through the reviewed write path, and it costs almost nothing); the `scholarchain-o1-count` DynamoDB table and S3 Vectors bucket (they belong to another line of the project and were not created by the 50K runs); the S3 bucket `scholarchain-b2-<account>-us-east-2` (Hadoop and Spark outputs, run inputs and the evidence of the runs; the course forbids deleting grading evidence before the instructor approves where it is archived); and the Terraform state bucket `scholarchain-tfstate-<account>-us-east-2`. The inventory script does not list the VPC, subnets, IAM roles and the S3 gateway endpoint (the platform foundation, no hourly charge), KMS keys or Secrets Manager secrets, so their current state was not inventoried; Cost Explorer shows a Secrets Manager charge of 0.000025 USD for November, which means a secret existed. Planned date for the retained items: not set by the owner; the rule applied is that they stay until the instructor approves the archival location.

Procedure used (each command typed by the owner): the read-only `scripts/ohio-inventory.sh <new file> <label>` before and after; for each store root, a saved plan in destroy mode (`plan -destroy -out=<file>` with `-chdir=<run root>/store`), read to check that it lists only that run's table, vector bucket and two indexes, then the saved plan applied. Mistake recorded: one plan was first made against the wrong run's root and was overwritten before any apply.
