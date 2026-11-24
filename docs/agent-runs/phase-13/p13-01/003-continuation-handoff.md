# Record 003 — P13-01 continuation handoff to the Phase 13 worktree session

- Date: 2026-11-14. Author: orchestrator in the Phase 5-rooted session.
- This session cannot route writes to subagents in this worktree: the guard blocks subagent writes outside `CLAUDE_PROJECT_DIR` (record 001 §4). Implementation, tests, replay, and review therefore continue in a session launched here.

## 1. Baseline gate observation (P13 worktree, `234cc8c`, JDK 17)

The orchestrator ran these from the main session in `/home/namkhanh/ScholarChain-phase13` at `234cc8c`, with `-java-home /usr/lib/jvm/java-17-openjdk-amd64`. Logs are in `gates/baseline/` (untracked).

| Command | Start → end (UTC) | Exit | Observed |
|---|---|---|---|
| `sbt -batch check` | 06:36:58 → 06:53:42 | **1** | `markTestRun failed, marker not written: hadoop: tests finished with result Failed`. 6,463 tests ran: `contractTests` 912, `core` 1,737, `core212` 1,737, `hadoop` 1,980, `sparkAnalytics` 97, and 0 in each of `entityResolution`, `rag`, `services`, and `storage`. One failed. `.claude/.last-test-run` was **not** written. |
| `sbt -batch packageJobs` | → 06:53:53 | 0 | Built `modules/hadoop/target/scala-3.3.9/hadoop-assembly-0.1.0-SNAPSHOT.jar` (15,162,648 B, SHA-256 `f59ea0a40760c8e0f694695415ad50ee2f80a20e7f6be5a7bc2363dab81e5045`) and `modules/spark/target/scala-2.12/sparkAnalytics-assembly-0.1.0-SNAPSHOT.jar` (3,172,762 B, SHA-256 `f557854743dc1152e0a8425b59281870c4306f0353608ab7c15c1aeff716a3db`). These are LOCAL builds from a tree whose only untracked path is the records directory. Neither jar has a job entry point (D-07, D-08). |
| `sbt -batch "hadoop/testOnly scholarchain.adversarial.hadoop.DblpProcessAdversarialSpec"` (diagnostic only) | 06:54:09 → 06:55:06 | 0 | 6 succeeded, 0 failed. The case "run root with a space" was REFUSED with exit `Some(2)`. |

**Baseline finding BF-1 (open, not P13 scope).**
- Failing test: `DblpProcessAdversarialSpec`, "a space or a comma in a run path: run or refused, and nothing outside the run directory", at `tests/adversarial/hadoop/src/test/scala/scholarchain/adversarial/hadoop/DblpProcessAdversarialSpec.scala:242`.
- In the full `check` it failed with `run root with a space: CLEAN_EXIT exit None, expected 0 or 2`: the parent observed no child exit code. Run alone, it passed once.
- Phase 11 recorded `sbt check` exit 0 with 6,463 tests at this same commit, in another worktree (memory record, not re-observed here).
- The evidence is consistent with a load- or timing-sensitive process test, but the cause is **not diagnosed**.
- Owner: `test-engineer` (`tests/**`), with `hadoop-engineer` consulted if the production runner is implicated.
- Effect on P13: `scripts/check.sh` must report the sbt gate as it is actually observed. A P13 `FULL_PASS` needs a green `sbt check` in the P13 session. Do not rerun repeatedly until one passes; an intermittent failure is reported as intermittent.

Log SHA-256: `sbt-check.out.txt` `b79f7486…b4c9`, `sbt-packageJobs.out.txt` `5ca77a03…be23`, `rerun-DblpProcessAdversarialSpec.out.txt` `0ef21105…6d0e`, `job-jars.sha256` `623ede36…18bc`, `exit-codes.txt` `151195de…7bdf`.

## 2. Launch command

Run this in a WSL terminal. Do not set or override `CLAUDE_PROJECT_DIR` yourself; Claude Code sets it from the launch directory.

```bash
cd /home/namkhanh/ScholarChain-phase13 && git rev-parse --show-toplevel && git branch --show-current && git rev-parse HEAD && claude
```

Expected before `claude` starts: `/home/namkhanh/ScholarChain-phase13`, `phase13/automation-local`, `234cc8ccafaa29a6a35791bcc91c0465b687d8df`.

First prompt for the new session:

```text
Continue WORK ORDER P13-01 as the ScholarChain orchestrator in this worktree.
Authoritative records: docs/agent-runs/phase-13/p13-01/000-003. Start at
record 003 §5 step 1. Human decisions for HD-1..HD-4 (record 003 §3): <state them here>.
```

## 3. Human decisions requested (none is assumed)

| ID | Decision | Recommendation | Effect if undecided |
|---|---|---|---|
| HD-1 | Who may execute the behavior harness cases that invoke `deploy.sh`, `rollback.sh`, `run-bounded-pipeline.sh`, or `cleanup.sh` against local stubs. The guard blocks direct execution by everyone except the operators (G-1 to G-3), and does not see inner commands (G-6). | (b) You run that subset yourself with `! bash tests/scripts/run.sh --group operator`, so the guard is never sidestepped. The alternative (a) is a recorded human authorization for `test-engineer` to run it inside the sandbox described in §4. | Those cases are authored and reviewed but not executed. The `check`, `package`, `plan`, `smoke`, `run-experiment`, and `archive` cases still run. |
| HD-2 | Install `shellcheck` (and optionally `gitleaks` for a secret scan) | Install `shellcheck` with your package manager. Other scanners are optional. | `check.sh` reports `SHELLCHECK=PENDING` and `SECRET_SCAN=PENDING`, and the full gate is not claimed. |
| HD-3 | The approval mechanism for `deploy.sh`: record format and location (outside the tree, or committed under `docs/agent-runs/**`), and the target environment name, account ID, and Region | Ratify the record format that `infra-engineer` proposes in P13. Supply real values only at Phase 14. | Deploy stays unexecutable. Its local rejection tests still run. |
| HD-4 | Confirm that no Phase 12 work exists outside this repository | If none exists, P13 authors the canonical `plan`, `deploy`, `rollback`, `smoke-test`, `run-bounded-pipeline`, and `cleanup` scripts, and Phase 12 adds Terraform and outputs to the proposed interface in §4. | P13 proceeds on that basis and records it as an assumption. |

## 4. Draft work orders (send from the worktree session; subagents get their role file, the project memory, and this text)

### WO-P13-I1 → `infra-engineer`

```text
WORK ORDER WO-P13-I1. Owner: infra-engineer. Checkout: /home/namkhanh/ScholarChain-phase13
(branch phase13/automation-local, baseline 234cc8c). Context: records 000-003 under
docs/agent-runs/phase-13/p13-01/ (read 000 for the full human requirements, 001 §5 and §8,
and 002).
Scala boundary: no build change in this order. If one is needed, return BLOCKED-ON
build-engineer and name the variant: core (Scala 3) or core212 (Scala 2.12).

Author only: scripts/lib/common.sh and scripts/{check,package,plan,deploy,rollback,smoke-test,
run-bounded-pipeline,run-experiment,archive-evidence,cleanup}.sh.
Limits: no AWS calls, no remote backend, no registry push, no installs, no Terraform
authoring. Do not execute deploy.sh, rollback.sh, run-bounded-pipeline.sh, or cleanup.sh
(guard G-1 to G-3). `bash -n` on every script is allowed.

Common contract:
- set -Eeuo pipefail, noninteractive, --help on every script.
- Step markers: "::step:: <script> <step> START|OK|FAIL|PENDING|SKIP-NOT-ALLOWED".
- Evidence labels: DRY_RUN | LOCAL_FIXTURE | REAL_INTEGRATED, written into every evidence
  file header.
- Exit codes: 0 ok, 1 gate failure, 2 usage, 3 missing prerequisite or pending dependency,
  4 refused by safety or approval, 124 timeout. Document them in --help.
- Evidence goes outside tracked source by default: ${SCHOLARCHAIN_EVIDENCE_ROOT}, or
  --evidence-dir. Never overwrite an existing run directory.
- Bounded timeouts (`timeout`) on every external tool call. Retry only listed idempotent
  read operations.
- Read no config value as a command. Manifests are data parsed with python3 against an
  allowlisted schema.
- Environment variable NAMES only in help and docs. Never print environment values.

Per script:
- check.sh: run the sbt `check` alias with JDK 17 (SCHOLARCHAIN_JAVA_HOME), plus the gates
  sbt check does not cover: validate-agent-files.sh, test-guard.sh, JSON parse of
  .claude/settings.json and .mcp.json, bash -n on scripts/** and .claude/hooks/*.sh,
  shellcheck when present, terraform fmt -check and validate when configuration exists,
  and the tests/scripts harness when present. Each absent input or tool is a named PENDING
  line, and the final verdict is FULL_PASS only when nothing is PENDING. A subset run
  reports SUBSET_PASS with exit 3.
- package.sh: run the real packageJobs alias. Locate the assembly jars from sbt, not by
  guessing. Record the source SHA, a dirty flag, paths, and SHA-256 in a manifest. Run
  dockerLocal only when services has a main class; otherwise SERVICE_IMAGE=PENDING with
  exit 3. A local image ID is labeled LOCAL_IMAGE_ID, never a digest. The image tag
  derives from the Git SHA.
- plan.sh: --env; terraform -chdir=infra/terraform/environments/<env> plan
  -detailed-exitcode -input=false -lock-timeout -out. Map 0=NO_CHANGES, 2=CHANGES, 1 or
  other=FAIL. Keep the full plan text and show -json. Record the plan SHA-256, commit,
  environment, account, Region, add/change/destroy counts, IAM changes, stateful
  replacements, and high-cost resources. Never apply. With no configuration: exit 3,
  PENDING(D-14). --dry-run makes no terraform or aws call.
- deploy.sh: refuse a dirty tree, a missing, malformed, mismatched, or expired approval, a
  plan SHA that differs from the approval, a plan commit that differs from HEAD, a stale
  plan (age bound), and a package manifest that differs from HEAD or is dirty. Refuse a
  wrong environment, account, or Region. A yes or force flag is not approval. Propose the
  approval record format (D-16, HD-3). The apply path is authored and never executed in
  P13. --dry-run validates and stops before any mutation.
- rollback.sh: target revision from a prior deployment record. Same approval, dry-run, and
  context checks. Smoke after rollback.
- smoke-test.sh: --base-url, --label, --timeout-seconds. Covers /healthz and /readyz,
  bounded POST /v1/query then job poll then result, GET /v1/evidence for one returned
  claim, an idempotent replay with the same Idempotency-Key, and one expected 4xx error
  model check. Fail on a claim without resolvable evidence, a timeout, or a schema
  mismatch. Loopback only unless --label REAL_INTEGRATED. Contract: README L2388-2579
  and the local-only 632801a routes (D-18).
- run-bounded-pipeline.sh: requires an approved run config (snapshot ID and hash from
  datasets/dataset-manifest.yaml, job list, limits). Records run IDs, config hash, and
  output locations. Every live submission waits on D-07, D-08, D-09, D-11, and exits 3
  with that reason. --dry-run validates and prints the plan of steps.
- run-experiment.sh: --manifest. Accept only manifests with an approval block that binds
  the manifest SHA-256 and a human approver. Reject LOCAL_FIXTURE manifests for any live
  mode. Record the SHA, limits, start and end time, Region, and metric locations.
- archive-evidence.sh: allowlisted inputs to a versioned directory with a SHA-256 manifest
  and provenance (source SHA, time, labels). Report a MISSING line per required item.
  Refuse secrets, *.tfstate*, .env*, datasets raw and private data, and every Phase 5
  evaluation path (docs/agent-runs/phase-05/**, any pool/, gold, label, ballot, or
  return file). Refuse to overwrite. Provide --verify <dir> for checksum verification.
- cleanup.sh: --preview (default) lists exact targets with retention decisions, from an
  inventory file. --execute requires a human approval record that binds the inventory
  SHA-256 and is not executed in P13. Reject a target outside the allowed scope, path
  traversal, globs, an empty target, or a protected class (state, logs, evidence, KMS,
  secrets).

Gate: bash -n on every script, shellcheck if present (else PENDING), --help output for
the safe scripts. Return the docs/agents.md report contract plus a script inventory table
(options, exit codes, labels, env var names, pending dependencies).
```

### WO-P13-T1 → `test-engineer` (after I1 returns)

```text
WORK ORDER WO-P13-T1. Owner: test-engineer. Checkout: /home/namkhanh/ScholarChain-phase13.
Write behavior tests under tests/scripts/** only (harness tests/scripts/run.sh with
--group safe|operator, stubs, fixtures). No production edits; report script defects as
findings.
Sandbox per case: mktemp work dir; a disposable git repo copy for tree-state cases;
`env -i` with only PATH=<stub dir>:/usr/bin:/bin, HOME and TMPDIR inside the work dir, and
no AWS_*, TF_*, or GITHUB_* variables. The stub terraform, aws, docker, and sbt record
every invocation to a call log and fail on unexpected arguments. A case fails if
a dry-run call log contains any mutation or cloud verb.
Cover: success paths that exist (check subset, package with stub sbt), missing tools,
missing inputs, malformed manifests, invalid options, gate failure propagation through
pipes and log capture, terraform exit codes 0, 1, and 2, dirty tree, stale or mismatched
plan and approval, wrong env, account, or Region, dry-run with no cloud or mutation calls,
smoke success, timeout, unsupported claim, and error path against a python3 loopback
fixture bound to 127.0.0.1, archive omissions, refusal of excluded paths, checksum
verification, cleanup preview, traversal, and out-of-scope rejection.
Fixture manifests carry LOCAL_FIXTURE visibly and must be rejected for live mode.
Run: `bash tests/scripts/run.sh --group safe`. Do not run the operator group (HD-1).
Report exact pass and fail counts.
```

### WO-P13-B1 → `build-engineer` (only on a demonstrated gap)

Use this only if I1 cannot locate the assembly outputs through existing sbt tasks. The order must state the variant: `hadoop` uses `core` (Scala 3), and `sparkAnalytics` uses `core212` (Scala 2.12). It must preserve both boundaries, and `sbt check` must run.

## 5. Sequence for the worktree session

1. Verify identity: `pwd`, `git rev-parse --show-toplevel`, `git branch --show-current`, `git rev-parse HEAD`, and `git status --porcelain=v1 --branch`. The only untracked path expected is `docs/agent-runs/phase-13/`. Compute `sha256sum docs/agent-runs/phase-13/p13-01/00*.md` and compare with the values in the session handoff.
2. Store the human answers to HD-1 through HD-4 as record 004.
3. Send WO-P13-I1, and store the report as record 005. Snapshot the tree before and after, and take the diff yourself.
4. Send WO-P13-T1, and store the report as record 006. Send WO-P13-B1 only if a gap is shown.
5. Orchestrator local runs. Write the transcripts under `docs/agent-runs/phase-13/p13-01/gates/`. That directory is untracked human-owned evidence: exclude it from the candidate manifest, and keep it out of the replay copy so it cannot affect clean-tree checks there.
   - `scripts/check.sh`
   - `scripts/package.sh`
   - `scripts/plan.sh --env <fixture> --dry-run`
   - `scripts/smoke-test.sh` against the fixture
   - `scripts/run-experiment.sh` with the fixture manifest in validate mode
   - `scripts/archive-evidence.sh` and `--verify`
   - `sbt check`

   Run the operator cases only per HD-1. Do not run `deploy.sh`, `rollback.sh`, `run-bounded-pipeline.sh`, or `cleanup.sh` from the main session; the guard blocks them.
6. Replay from a disposable copy:
   - `git clone --no-hardlinks /home/namkhanh/ScholarChain-phase13 <scratch>/replay` (yields `234cc8c`).
   - Overlay the candidate files from a recorded manifest (`scripts/**`, `tests/scripts/**`), and record SHA-256 per file.
   - Label it `DISPOSABLE COPY — baseline 234cc8c + uncommitted candidate overlay; not a committed clean checkout`.
   - Run the command sequence there, capturing commands, timestamps, stdout/stderr, and exit codes.
7. Send to `code-reviewer`: the exact candidate diff, the evidence paths, and records 000–006. Store its verdict. Route each repair to the owner, rerun the affected checks, and get a fresh verdict.
8. Assemble the deliverable records:
   - script inventory
   - copy-pastable command sequence
   - transcript
   - checksum manifest and test results
   - verdict
   - updated register (record 002 superseded)
   - HQ handoff and report contract

   Present the local candidate for project-owner acceptance. Do not commit, merge, or push.
