# Record 000 — Work order P14-LOCAL-01 and addendum P14-LOCAL-01-HQ (verbatim, as received)

- Received by the main orchestrator session rooted at `/home/namkhanh/ScholarChain` on 2026-11-14.
- The text below is reproduced as received. The orchestrator authored none of it.
- It is a work order, not a human acceptance or execution authorization record.

## A. Work order P14-LOCAL-01

```text
WORK ORDER P14-LOCAL-01 — Deployment record and local rehearsal

Act as the ScholarChain main orchestrator.
Implementation owner: deploy-engineer.
Scope: LOCAL PREPARATION ONLY.

Produce a fillable deployment record and a clearly labeled local rehearsal.
Actual deployment status must remain PENDING.
Do not claim Phase 14 completion or cloud readiness.

USER AUTHORIZATION AND BOUNDARIES

The instructor permitted parallel preparation of later phases.
Phase 5 remains OPEN; its 200-pair evaluation is handled separately.
Preserve its working tree, uncommitted work, freeze artifacts, and evaluation data.

This order explicitly authorizes local deployment-record preparation and
fixture/tabletop rehearsal. It does not authorize cloud execution.

No AWS calls, external paid calls, new data acquisition, image push, deployment,
Terraform apply/destroy, live rollback, or real cleanup.
Do not inspect credentials, secret files, .env files, or private keys.

The runtime spending ceiling is USD 25 TOTAL across AWS and external providers.
This is a ceiling, not spending authorization. Historical USD 200 planning
figures do not authorize this run. Local rehearsal external spend must be zero.

1. VERIFY THE ACTUAL LOCAL CHECKPOINT

The orchestrator performs read-only preflight in ~/ScholarChain before writing.

Run and capture separately:
- git rev-parse --show-toplevel
- git branch --show-current
- git rev-parse HEAD
- git status --porcelain=v1
- git diff --stat
- git diff --cached --stat
- git worktree list --porcelain

Read completely:
- ~/cs441-reference/course-project/README.md
- applicable AGENTS.md files
- CLAUDE.md
- docs/agents.md
- .claude/agents/deploy-engineer.md
- .claude/agents/infra-engineer.md
- .claude/agents/test-engineer.md
- .claude/agents/code-reviewer.md
- .claude/commands/deploy.md and rollback.md
- relevant phase evidence and published Phase 12/13 handoffs, if present.

Identify applicable hooks and command restrictions without reading secrets.
Record the assignment checkout revision and README blob/hash.
Compare local rules with this order; report material differences.

Historical anchors, not assertions about current HEAD:
- Phase 4 local acceptance:
  6a4182d921fed1d625607a66621ff443b14a51db
- Phase 4 report addendum:
  234cc8ccafaa29a6a35791bcc91c0465b687d8df

Resolve these commits locally and verify ancestry where available.
Do not assume remote main represents the local Phase 5 checkpoint.

2. ISOLATE PREPARATION

Use an existing isolated Phase 14 checkout if its baseline and ownership
are documented and suitable.

Otherwise, the orchestrator may create a separate Git worktree and phase
branch from an already agreed committed baseline. The accepted Phase 4
addendum commit is suitable for historical fixture-only preparation if no
newer agreed baseline is available; record that later integration is absent.

Never branch-switch, stash, reset, clean, stage, commit, or merge in the active
Phase 5 checkout. Do not silently include uncommitted Phase 5 changes.

Start the phase session from the isolated worktree root so project-relative
ownership and hooks apply there. Do not copy or modify constitutional files
to bypass a restriction.

Record baseline SHA, worktree path, branch, and clean/dirty status.
Keep evidence of the original Phase 5 status and compare it after preparation.
Account for concurrent Phase 5 activity without overwriting it.

3. RESPECT OWNERSHIP

Route through the main orchestrator:
- deploy-engineer: reports/deployments/** only.
- infra-engineer: deployment, smoke, rollback, archive and cleanup scripts;
  Terraform and automation changes.
- test-engineer: independent checks within its assigned test territory.
- code-reviewer: read-only verdict; orchestrator archives its returned report.
- docs/agent-runs/**: orchestrator-assembled evidence; do not fabricate
  human acceptance.

deploy-engineer must not author scripts, Terraform, application code,
shared contracts, or tests outside its territory.

The normal deploy-engineer execution prerequisites are not satisfied by this
order. Its authorization here covers local records and rehearsal only.
Keep every live execution gate intact.

Observe operator command restrictions. Do not use shell wrappers, command
chaining, alternate interpreters, or a mocked executable to bypass them.
If a required local execution mode is missing, record a request for its owner
and continue the document-based rehearsal.

4. CREATE THE FILLABLE DEPLOYMENT RECORD

Use the existing report convention, or otherwise:
reports/deployments/phase-14/deployment-record-template.md

Include these explicit states:
- preparation status
- rehearsal status and evidence type
- independent review status
- human acceptance status
- actual deployment status: PENDING

Leave unverified values UNKNOWN/PENDING. Never prefill approval.

The operator verification fields must cover:

Provenance:
- deployment ID, operator, reviewer, environment
- full reviewed source commit SHA and clean-tree evidence
- review report revision and acceptance reference
- packaged artifact checksums, immutable image digests and task revisions
- configuration revision and dependency/schema versions.

Reviewed plan:
- exact saved plan path, SHA-256 and source revision
- review reference, add/change/destroy/replacement summary
- IAM/security changes and stateful-resource actions
- state/backend/workspace identity without secret content
- explicit invalidation rules: changed plan, source, target, configuration,
  state assumptions or expired approval requires renewed verification.

Target and authorization:
- account and Region, to be confirmed by the operator at execution time
- exact approved command, arguments and working directory
- human authorization reference, timestamp and authorized scope
- approval for any rollback or teardown action, recorded separately.

Cost and bounds:
- AWS plus provider spending already incurred, if known
- remaining allowance under the combined USD 25 ceiling
- estimate source/date, maximum duration, capacity/concurrency limits
- startup, failure, rollback and retained-resource costs
- stop condition, operator monitoring and shutdown responsibility
- distinguish budget alerts from an immediate spending hard stop.

Execution:
- ordered prerequisites and steps
- per-step deadline, retry limit and total deadline
- expected outputs and evidence locations
- service stabilization, image/task verification and alarm checks
- smoke request, expected evidence IDs and pass/fail criteria
- abort criteria and approved recovery decision
- post-run inventory, retained resources, expiry and teardown owner.

For each field, identify what the operator checks, against which artifact,
and what mismatch prevents execution.

Do not create a real Terraform plan or invent account IDs, resource IDs,
image digests, approvals, pricing, or integrated outputs.

5. PREPARE AND PERFORM A LABELED LOCAL REHEARSAL

Create:
reports/deployments/phase-14/local-rehearsal.md

Reuse existing local fixtures, sample records, published contracts and
approved local-only script modes where available.

First inspect scripts and their transitive commands. A name such as --dry-run
does not establish safety. Run only an existing, reviewed, approved mode that
cannot contact cloud/provider endpoints or mutate external resources.

If no such mode exists, perform a document-based fixture/tabletop rehearsal
using Read and Write. Label it TABLETOP; list script execution as NOT RUN.
Do not claim that a tabletop validates real timeouts, scripts, services or AWS.

Exercise and record expected versus observed results for:
A. Happy path: prerequisites -> ordered steps -> stabilization -> image/task
   verification -> smoke validation -> evidence archiving -> inventory.
B. Dirty source tree or missing human authorization: execution rejected.
C. Plan checksum, target, revision or image digest mismatch: execution rejected.
D. Stabilization deadline exceeded: bounded stop; no indefinite wait or
   unbounded retry.
E. Health passes but readiness or evidence-backed smoke fails: deployment
   success withheld; collect evidence and evaluate the approved rollback gate.
F. Rollback: select the recorded prior revision, require its approval,
   validate recovery; if no prior deployment exists, record that limitation
   and the separately approved recovery alternative.
G. Teardown: classify ephemeral, stateful, retained evidence and shared
   resources; create fixture before/after inventories and explain retention.
   Execute no cleanup commands.

Use synthetic identifiers visibly prefixed FIXTURE where needed.
For smoke validation, follow an existing bounded question/sample through
response, evidence IDs and audit/trace linkage. Check a material claim against
the fixture source. If the runtime cannot run locally, show expected results
and mark actual API execution NOT RUN.

Separate:
- commands actually executed and their outputs/exit codes
- observed local behavior
- simulated/tabletop transitions
- future real integration checks.

A simulated timeout is not an observed stabilization timeout.
A fixture rollback is not a live rollback.
Do not fabricate logs or timestamps for operations that did not occur.

6. RECORD DEPENDENCIES WITHOUT STOPPING INDEPENDENT WORK

Create a dependency table in the phase report:
producer | exact artifact/contract | required revision/hash |
available revision | consumer use | readiness | exact rerun command.

Resolve actual producer names and paths from repository ownership.
Include, where applicable:
- Phase 12 reviewed infrastructure, saved plan, target and cost review
- Phase 13 reviewed scripts, approved local mode and rollback/cleanup policy
- build/service artifact digests and readiness/API contracts
- graph/storage/RAG sample manifests, schemas and evidence contracts
- reviewer verdict and explicit human execution authorization.

Record exact existing commands when available.
Otherwise write COMMAND PENDING — producer must publish it.
Do not invent runnable script interfaces.

Continue all independent local preparation while individual inputs are missing.
Do not inspect or copy Phase 5 held-out pair labels, IDs or ballot contents.

7. VALIDATION, REVIEW AND HANDOFF

Validate record completeness, evidence links, internally consistent states,
scenario coverage, and separation of fixture versus real results.

Route independent verification to test-engineer and read-only review to
code-reviewer through the orchestrator, following current repository procedure.
Route findings to the relevant owner, repair, and rerun affected checks.
Do not create implementation-mirroring tests for Markdown-only changes.

Run repository-required gates where applicable and permitted.
Never claim sbt check or another check passed without its observed result.
Do not weaken hooks or reinterpret a blocked command as a pass.

Return the repository report contract plus:
- actual local checkpoint and isolated baseline
- files created/modified and owning agent
- fillable deployment record location
- rehearsal method and expected-versus-observed matrix
- exact commands run, exit codes and checks not run
- independent review verdict and unresolved findings
- ready artifacts for Phase 12/13 and later execution
- dependencies with producer, artifact, revision and rerun command
- Phase 5 preservation comparison
- next owner/human acceptance gate.

HQ handoff must distinguish completed local preparation, test evidence,
ready downstream artifacts, and waiting dependencies.

Actual deployment status: PENDING.
Phase 14 completion: NOT CLAIMED.
Do not commit, push, deploy, clean up resources, or record human acceptance
under this work order.

Begin preflight now and continue through every independently executable
local preparation item.
```

## B. Addendum P14-LOCAL-01-HQ

Received after the human interrupted (rejected) one read-only preflight tool call. The session-name line `ScholarChain-Phase14` followed the addendum.

```text
ADDENDUM P14-LOCAL-01-HQ — P7 binding publication and target continuity

Apply this to the current work order. Preserve completed work and continue
independent local preparation. Do not restart the phase.

Scope: DESIGN COMPARISON ONLY against pinned P7 revision:
1581466181be4eac23bd164497bdb3dd8c1800d6

No publication, load, provisioning, cloud calls, deployment, live rollback,
or teardown is authorized. Actual deployment remains PENDING.

HQ INPUT

- Each physical vector index belongs to one release.
- The loader consumes an already published binding.
- run-targets-v2 pins the SHA-256 of each binding.
- Current ports can establish equivalent content after restoration.
- versionId is not supported.

These are handoff statements to verify against the pinned implementation.
Do not treat them as evidence that P12/P13/P14 integration is complete.

1. INSPECT THE PINNED REVISION

The orchestrator must resolve the full commit locally and inspect its exact
schema, reader binding v2, run-targets-v2, relevant ports, coordinator/loader,
tests and published handoff records.

Use read-only inspection without switching the active Phase 5 checkout,
merging, cherry-picking, or importing P7 implementation into this phase.

Respect deploy-engineer operator restrictions: the orchestrator supplies
source excerpts and provenance where the deploy role cannot inspect them
through its permitted command forms.

Record actual paths, symbols, schema versions and relevant test evidence.
If the commit is unavailable, do not fetch under this local-only order.
Continue a clearly labeled provisional design comparison and identify the
exact missing source artifact. Do not invent field names or hash rules.

2. DOCUMENT PUBLICATION ORDER

Add a design note under the owned reports/deployments/phase-14 territory.
Describe the required sequence, distinguishing existing behavior from
proposed coordination:

a. Receive reviewed P12 target/definition outputs and the P13 package,
   including the P8 generation/model fingerprint references it requires.
b. Verify release ownership, target definition, package provenance, binding
   bytes/checksums and every field the pinned P7 reader actually checks.
c. Establish who controls target mutation from the final verification through
   publication and load. Identify the operator, verifier and mutation owner
   separately; do not infer that a lock/control already exists.
d. Publish the binding through the future approved path, verify the published
   artifact, and ensure run-targets-v2 pins the correct binding SHA-256.
e. Permit load only after publication and all required verification.
   The loader consumes existing targets/bindings; it does not provision an
   index or silently recreate/rewrite a binding.
f. Describe the readiness/serving gate after load using published contracts.
   Do not invent a promotion mechanism.

For each transition state:
producer, input artifact/revision, responsible actor, verification,
failure condition and evidence to retain.

Any proposed coordination must account for the interval between verification
and use. A successful check alone does not guarantee continued target validity.

3. IDENTIFY WHO CONFIRMS TARGET VALIDITY

Distinguish:
- P12: target definition/provisioning contract and mutation controls.
- P13: package/schema/byte-level checksum contract.
- P14: operator sequencing and execution-time verification records.
- P7: the actual validations and lifecycle checks implemented by its ports.
- P8: generation and fingerprint provenance.

State which actor invokes each check, which port performs it, and whether it
is available now or remains a dependency. Do not claim that a schema match
proves a live target exists.

4. HANDLE TARGET LOSS AND RESTORATION

Provide a decision table for:
- missing or invalid target before binding publication;
- loss after publication but before load;
- loss during load;
- restoration with mismatching content/definition;
- restoration with equivalent content.

For each case describe the proposed stop/fail-closed behavior, retained
evidence, recovery owner, required approvals and revalidation before retry.
Contrast the proposal with actual pinned P7 behavior; report any gap.

Do not automatically recreate targets, reuse a partially completed attempt,
republish bindings, or promote a release without a verified contract.

Explicitly document:
Current ports can verify equivalent content after restoration.
They cannot establish immutable target-version identity or prove uninterrupted
existence. Neither a binding checksum nor equivalent restored content supplies
the missing versionId guarantee.

If stronger continuity is required, assign the port/contract question to P7
and infrastructure coordination to P12. Keep it pending rather than claiming
the current implementation provides that guarantee.

5. RETURN AN OWNER-ROUTED COMPARISON

Include:
requirement | pinned P7 source | P14 design |
matched / mismatch / unverified | exact gap | responsible owner |
required artifact/revision | recheck procedure.

Prepare questions for P12/P13 only where their artifacts are missing.
Do not author their outputs, scripts or shared schemas.

Have the updated P14 report reviewed under the existing phase procedure.
Keep historical rehearsal evidence separate from this new design comparison.
Do not claim tests were executed merely because committed tests were read.

Return a concise Vietnamese HQ handoff containing:
- pinned P7 revision and sources actually inspected;
- design points that match;
- exact mismatches and owners;
- publication ordering and target-validity responsibility;
- restoration limitations and remaining dependencies.

If inspection or review is still pending, label the handoff DRAFT.
Do not send messages externally or record human acceptance.
```
