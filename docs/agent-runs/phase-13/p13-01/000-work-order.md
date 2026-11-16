# Record 000 — Human work order P13-01 (verbatim)

- Received: 2026-11-14, in the orchestrator session rooted at `/home/namkhanh/ScholarChain` (Phase 5 checkout).
- Stored by: orchestrator (main session). Human-owned evidence; not an agent artifact.

```text
WORK ORDER P13-01 — Local build and deployment automation preparation

Act as the ScholarChain orchestrator. Execute the authorized local work;
do not return only a proposal.

Primary implementation owner: infra-engineer.
Route build/package definitions to build-engineer, independent tests to
test-engineer, and read-only review to code-reviewer. Subagents must not
invoke one another. Follow the actual repository ownership and gates.

AUTHORIZATION AND LIMITS

- Local preparation and local verification only.
- No AWS execution, cloud API inspection, remote Terraform backend access,
  registry pushes, external paid calls, or new dataset acquisition.
- Do not enable disabled MCP servers or weaken hooks.
- The project-wide runtime spending ceiling is USD 25 across AWS and
  external providers combined. This is not authorization to spend.
- Phase 5 remains OPEN. Preserve its active checkout and uncommitted work.
  Do not read, copy, or archive held-out labels, candidate IDs, or ballots.
- The instructor permitted later-phase preparation in parallel.
- Phase 4 acceptance:
  6a4182d921fed1d625607a66621ff443b14a51db
- Phase 4 report addendum:
  234cc8ccafaa29a6a35791bcc91c0465b687d8df
- These are historical checkpoints, not assertions about current local HEAD.

1. VERIFY SOURCES AND THE ACTUAL CHECKPOINT

Begin with read-only inspection in WSL:

cd ~/ScholarChain
pwd
git rev-parse --show-toplevel
git branch --show-current
git rev-parse HEAD
git status --porcelain=v1 --branch
git worktree list --porcelain
git log -5 --oneline

Read:
- ~/cs441-reference/course-project/README.md, especially the ownership
  matrix, Phases 12–14, automation requirements, and their gates.
- Applicable AGENTS.md files.
- CLAUDE.md and docs/agents.md.
- Relevant .claude/agents role files, settings, hooks, and command rules.
- Current build aliases, packageJobs definition, packaging inputs,
  scripts, Terraform files, and published Phase 12 handoffs.

Record the assignment clone revision and README hash, actual local branch,
HEAD, tracked/untracked status, worktrees, and relevant tool versions.
Do not dump credentials, environment values, state, or private datasets.

2. ISOLATE PHASE 13 BEFORE WRITING

Prefer an existing isolated Phase 13 checkout if its purpose, baseline,
and status can be verified.

Otherwise use the committed addendum
234cc8ccafaa29a6a35791bcc91c0465b687d8df
as the authorized initial baseline for a new phase13/automation-local
branch and sibling worktree such as ~/ScholarChain-phase13.

Verify that the commit exists and includes Phase 4 acceptance.
If the branch or directory already exists, inspect it rather than
overwriting or deleting it.

Do not stash, reset, clean, switch, stage, or commit the active Phase 5 tree.
Do not automatically substitute its current HEAD as the baseline.
Do not merge or cherry-pick unpublished work from another phase.

Ensure the Claude session and subagents operate with the isolated worktree
as their actual project root, following the hook rules. Do not bypass a
worktree/session restriction by changing environment variables. If a new
session is required, provide its exact launch command and a continuation
handoff.

3. COORDINATE SHARED OWNERSHIP

Inspect published Phase 12 contracts before changing shared scripts.
Record the baseline revision and the exact files P13 will author.

- infra-engineer owns scripts/**.
- Phase 12 remains responsible for Terraform resource design and outputs.
- build-engineer owns build.sbt, project/*, docker/**, and packaging inputs.
- experiment-engineer owns experiment manifests and raw collectors.
- service-engineer supplies API routes and smoke-test expectations.
- Orchestrator assembles human-owned docs/agent-runs/** evidence.

Do not create competing implementations of a shared script. Where a
Phase 12 contract is unpublished, prepare an explicit proposed interface
and keep the dependent integration pending. Continue independent work.

4. IMPLEMENT THE SOURCE-CONTROLLED INTERFACE

Use the assignment names, existing conventions, and real build tasks:

scripts/check.sh
scripts/package.sh
scripts/plan.sh
scripts/deploy.sh
scripts/smoke-test.sh
scripts/run-bounded-pipeline.sh
scripts/run-experiment.sh
scripts/archive-evidence.sh
scripts/cleanup.sh

Also coordinate scripts/rollback.sh required by Phase 12.

Prefer small scripts and a shared helper only where useful.
Do not add Jenkins or optional CI infrastructure during this work order.

Required behavior:

CHECK
- Validate constitution files, JSON, hooks, shell syntax, contracts,
  schemas, Scala formatting, compilation, and tests.
- Reuse sbt check after inspecting its actual coverage.
- Add only genuinely missing gates; do not fabricate task names.
- Include Terraform fmt/validate when real local configuration and
  prerequisites exist.
- Missing required inputs must be explicit failures or named pending gates,
  never silent successful skips.
- A documented local subset may pass, but must not imply the full gate passed.

PACKAGE
- Invoke actual Hadoop/Spark packaging tasks; inspect sbt packageJobs.
- Package available services through their real definitions.
- Record source SHA, artifact paths, SHA-256 checksums, and image tags.
- Distinguish local image IDs from registry/deployed digests.
- Do not invent absent service packages or use fixture digests as real ones.
- Preserve Scala 3 application/core and Scala 2.12 sparkAnalytics/core212
  boundaries. Route build changes to build-engineer.

PLAN / DEPLOY / ROLLBACK
- Author and test interfaces locally without contacting AWS.
- Real planning must preserve full plan output and record plan checksum,
  source SHA, environment, account, Region, action counts, IAM changes,
  stateful replacements, and high-cost actions.
- Handle Terraform detailed-exitcode correctly: 0=no changes,
  2=changes, 1=error.
- Deploy must reject dirty source, missing/mismatched approval, stale plans,
  wrong environment/account/Region, and incompatible package identity.
- Approval must bind the actual plan checksum and deployment context.
  A generic YES flag must not substitute for the documented approval.
- Live apply/deploy/rollback remain unexecuted and separately authorized.
- Do not permit arbitrary command execution from manifests or configuration.

SMOKE / PIPELINE / EXPERIMENT
- Smoke covers health/readiness, a bounded collaboration query, evidence
  for a returned claim, idempotency, and an expected error.
- Use loopback fixtures until actual service contracts are available.
- Bounded pipeline records snapshot/hash, job configuration, run IDs,
  limits, and output locations.
- Experiment command consumes an explicitly approved manifest and records
  SHA, limits, timestamps, Region, and metric locations.
- Local fixture manifests must be visibly labeled and cannot authorize
  paid or live execution.

ARCHIVE / CLEANUP
- Archive allowlisted evidence with hashes and provenance.
- Report missing required evidence. Exclude secrets, Terraform state,
  private data, and Phase 5 evaluation material.
- Never overwrite immutable raw run evidence.
- Cleanup preview lists exact targets and retention decisions.
- Destructive execution requires the documented human invocation and
  approval; no live deletion is authorized here.
- Preserve required logs, state, reports, and evidence.
- Test path boundaries and reject unsafe or ambiguous cleanup targets.

ALL COMMANDS
- Strict error handling, noninteractive operation, useful --help,
  greppable step markers, explicit exit statuses, bounded timeouts.
- Retry only safe idempotent operations.
- Dry-run must not contact cloud services, push images, or mutate resources.
- Label DRY_RUN, LOCAL_FIXTURE, and REAL_INTEGRATED evidence distinctly.
- Do not convert missing dependencies into an apparently successful run.

5. EXERCISE LOCAL BEHAVIOR

Have test-engineer add meaningful behavior tests under tests/**.

Use local doubles and loopback fixtures to verify:
- Successful local validation/package paths that actually exist.
- Missing tools, missing inputs, malformed manifests, and invalid options.
- Gate failures propagate through pipelines and log capture.
- Terraform exit codes 0, 1, and 2 are interpreted correctly.
- Dirty-tree and stale/mismatched-plan rejection.
- Dry-run produces no cloud or mutation calls.
- Smoke success, timeout, unsupported claim/evidence failure, and error path.
- Evidence archive omissions and checksum verification.
- Cleanup preview and traversal/out-of-scope target rejection.

Keep operational-script tests isolated from real credentials and resources.
Do not have infra-engineer execute prohibited deploy/rollback/cleanup
operations. Route safe local harness execution according to role rules.

Run applicable shell checks, selected available local security checks,
new behavior tests, and sbt check. Record missing prerequisites without
claiming they passed. Do not install or upgrade tools silently.

6. CLEAN-CHECKOUT REPLAY AND REVIEW

Produce an executable local sequence using actual final flags and paths.
State prerequisites and environment variable NAMES, not secret values.

Replay from a fresh isolated copy of the exact candidate content.
If the candidate is not committed, use a disposable copy with a recorded
file manifest/hash, exclude ambient outputs, and label this accurately.
Do not claim a clean committed checkout was tested when it was not.

Capture actual commands, timestamps, stdout/stderr, exit codes, source
identity, and generated evidence. Keep artifacts outside tracked source
where necessary so generated evidence does not invalidate clean-tree checks.

Have code-reviewer review the exact candidate diff and supplied evidence.
The reviewer is read-only and does not author its report file.
Route repairs to owners, rerun affected checks, and obtain a fresh verdict.
Do not hand-edit test freshness markers.

7. RETURN THE FIRST DELIVERABLE

Assemble under the repository's Phase 13 evidence convention:
- Source/checkpoint and ownership record.
- Script inventory with actual options and behavior.
- Copy-pastable clean-checkout local command sequence.
- Actual local and dry-run transcript.
- Artifact checksum manifest and test results.
- Independent review verdict.
- Dependency register:
  consumer command | producer | exact artifact/contract |
  revision/hash or UNPUBLISHED | rerun command | status.
- Concise HQ handoff: completed work, evidence, ready consumers,
  waiting dependencies, and next acceptance gate.

Identify actual missing package definitions, service/API contracts,
Terraform outputs, experiment manifests, approval records, and deployed
digests with their real producers. Do not guess their revisions.

Continue every independent local item despite individual dependencies.
Finish with the repository report contract and exact unresolved gates.

Do not claim Phase 13 complete from fixtures or dry-run evidence.
Present the reviewed local candidate for project-owner acceptance.
Do not commit, merge, push, deploy, spend, or delete resources without the
applicable existing authorization.
```
