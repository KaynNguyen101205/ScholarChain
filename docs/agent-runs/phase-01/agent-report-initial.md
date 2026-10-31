The factory-engineer finished and is stopping for your ratification. It created 33 files of untracked work (32 new, plus `docs/agent-runs/phase-01/prompt.md`, which already existed), and I confirmed there are no new commits.

**One departure from what you asked:** the report is about 110 KB, so everything below is verbatim except §8, the full contents of all 30+ files. That section is in the saved report, lines 173–2136:
`/home/namkhanh/.claude/projects/-home-namkhanh-ScholarChain/448636f4-2194-40cd-8e7f-bdb2904c5dc3/tool-results/toolu_011v4Nx1jYm3MJN25MPjwikg.txt`

**Orchestrator notes:**
- **Hot-load goes further than the report says:** the 17 new agents also became available in this session, not just the hooks and settings.
- **Not re-verified:** I only checked `git status` and `git log`. All validation results below are the agent's own and I didn't re-run them.
- **`code-reviewer` hasn't reviewed this diff:** the matrix gates ratification on that review, and I didn't start it because you told me to stop here.
- **Harness flag on the report:** it was marked as instruction-shaped because it quotes `settings.json`. I acted on nothing in it, including its delete-`settings.json` advice, which is yours to decide.

---

# Phase 01 factory report (awaiting human ratification)

## Read this first

1. **The proposal went live in this session.** Once `.claude/settings.json` existed, Claude Code 2.1.316 loaded its hooks mid-session. B6 and the seed both assume nothing takes effect before restart, and that assumption was wrong. The hooks blocked my own Bash calls three times and validated every later Write. This is not ratification and I do not treat it as such. **If you reject the proposal, delete `.claude/settings.json`, because it stays active until you do.** Details are under Verification.
2. **`docs/agent-runs/README.md` is BLOCKED-ON human creation (B8).** The proposed content is in Appendix C.
3. **The `verify-tests-ran.sh` temp-repo simulations are NOT RUN (B8).** Appendix D has the script for you to run.
4. **Docker does not work on this machine.** `/usr/bin/docker` returns an I/O error, so the `github` and `terraform` MCP servers cannot start until Docker Desktop WSL integration is restored.

## 1. Summary

I created the proposed ScholarChain agent-control system from the matrix at course-project commit a139f4a (confirmed as HEAD with `git rev-parse`). It has `CLAUDE.md`, `docs/agents.md`, 17 new agent files (the seed is unchanged, making 18), four required hooks, one guard regression helper with stored fixtures, five commands, `.claude/settings.json`, and `.mcp.json`. Everything is a bootstrap proposal. I did not commit, push, start an MCP server, call AWS, or create build or application files. Validation passes, and the 210 stored guard cases pass as SIMULATED after I fixed real defects those cases exposed. I did not read the reference tutorial repository.

## 2. Authority

- Bootstrap case in the seed, using the matrix "Agent authority and ownership matrix" at a139f4a, read together with "The reference agentic control model", "Required factory artifacts", "Required hook and permission behavior", "Required MCP policy", and "Recommended repository layout".
- Work order Parts A and B, with B8 overriding B1 and B6 where they conflict.
- B2 paths and the B3 reviewer tool selection are proposed human-architect refinements, not verbatim matrix text. No matrix has been ratified yet.

## 3. Files changed

All are new and untracked. `.claude/agents/factory-engineer.md` is unchanged. `docs/agent-runs/phase-01/prompt.md` was not touched.

- `/home/namkhanh/ScholarChain/CLAUDE.md`
- `/home/namkhanh/ScholarChain/docs/agents.md`
- `/home/namkhanh/ScholarChain/.mcp.json`
- `/home/namkhanh/ScholarChain/.claude/settings.json`
- `/home/namkhanh/ScholarChain/.claude/agents/` (17 files): build-engineer, domain-engineer, dataset-engineer, hadoop-engineer, entity-resolution-engineer, spark-engineer, storage-engineer, rag-engineer, service-engineer, test-engineer, code-reviewer, infra-engineer, deploy-engineer, experiment-engineer, documentation-engineer, incident-responder, dependency-updater
- `/home/namkhanh/ScholarChain/.claude/hooks/`: guard-dangerous.sh, verify-tests-ran.sh, format-scala.sh, validate-agent-files.sh, test-guard.sh, fixtures/guard-cases.tsv
- `/home/namkhanh/ScholarChain/.claude/commands/`: deploy, rollback, incident, run-pipeline, experiment

`test-guard.sh` and `fixtures/guard-cases.tsv` are additions not listed in Part A. B6 calls for stored fixture files, and these sit inside my controlled paths.

## 4. Widenings

These are initial grants, all proposals, and none takes effect through this document.

| Grant                                                                                                                                                                               | Reference                                                                                       |
| ----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | ----------------------------------------------------------------------------------------------- |
| Read, Grep, Glob, Write, Edit, Bash for build, domain, dataset, hadoop, entity-resolution, spark, storage, rag, service, test, infra, experiment, documentation, dependency-updater | Matrix "Creates and owns" and "Primary gate" for each row; gates need `sbt check` or equivalent |
| Read, Grep, Glob for `code-reviewer`                                                                                                                                                | B3 (no Bash)                                                                                    |
| Read, Grep, Glob, Write, Bash for `deploy-engineer` (no Edit); Bash limited by a hook to five scripts plus read-only git                                                            | Matrix row; Part A item 3                                                                       |
| Read, Grep, Glob, Write, Bash for `incident-responder`; Bash limited by a hook to rollback and smoke-test scripts plus read-only git                                                | Matrix row                                                                                      |
| `infra-engineer`: `mcp__aws-api__call_aws`, 7 Terraform registry tools, 2 AWS docs tools                                                                                            | Part A item 3 ("read-only cloud inspection tools"); MCP policy                                  |
| `storage-engineer`: 2 AWS docs tools                                                                                                                                                | MCP policy. **Proposal; not named in the matrix**                                               |
| `incident-responder`: `call_aws`, `list_issues`, `issue_read`                                                                                                                       | MCP policy. **Proposal; not named in the matrix**                                               |
| `dependency-updater`: 6 read-only GitHub tools                                                                                                                                      | "vulnerability review" gate. **Proposal; not named in the matrix**                              |
| Permission allow list in `settings.json`                                                                                                                                            | Part A item 4. **It became active early; see Verification**                                     |

## 5. Floor invariants

| Invariant                              | Status                | Note                                                           |
| -------------------------------------- | --------------------- | -------------------------------------------------------------- |
| Dangerous-command guards               | Intact                | Text matching only; not a sandbox                              |
| Test-stop hooks                        | Intact, partly tested | Wired to Stop and SubagentStop; temp-repo cases NOT RUN        |
| Formatter behavior                     | Intact, at risk later | `scalafmt` is not installed, so it only warns. See Open issues |
| Secret reads denied                    | Intact                | Limits under Enforcement                                       |
| `terraform apply` and `destroy` denied | Intact                | Deny rules plus guard                                          |
| Destructive AWS denied                 | Intact                | Deny rules plus guard                                          |
| Force pushes denied                    | Intact                | Deny rules plus guard                                          |

All guard-based invariants are **at risk if a hook cannot launch**. Claude Code treats only exit 2 as blocking, so exit 126 or 127 from a launch failure would probably fail open. A script cannot catch its own launch failure. This is unverified; see probe 8 in Appendix B. Deny rules in `settings.json` are independent of the hooks but match prefixes only, so they would not catch `echo 'terraform destroy'`.

### Enforcement: what is real and what is not

- **Bash guard:** normalized text matching. It misses script file contents, variable indirection, encodings, and other languages such as a Python `subprocess` call. It also does not inspect the commands inside approved scripts.
- **False positives:** it blocks harmless text that mentions forbidden commands, including commit messages and heredocs. This happened to me twice.
- **Edit/Write fence:** covers file tools only. Bash writes get a best-effort check on controlled files alone. `test-engineer` holds Bash, so its fence is not a filesystem sandbox.
- **Secrets:** a recursive grep over a parent directory can still read a secret file, and environment variables are not covered.
- **MCP:** I added a hook branch that fences the four project servers by `agent_type` and re-applies the AWS rules to `call_aws`. Server read-only modes and IAM remain the real write barriers.
- **Stop gate:** best effort, not proof. The loop guard lets a second stop attempt through.
- **Main session:** it can still write non-controlled files inline. B4 did not ask for this to be blocked.

## 6. Audits

**Collision audit: PASS.** The highest routing overlap is 0.18 (Jaccard), between `deploy-engineer` and `incident-responder`, on generic words only. Commands have unique names. Each hook has one responsibility. Rollback is deliberately shared by those two as operators, split by situation in `rollback.md`.

**Orphan audit: PASS, with one disclosed item.** 18 of 18 agents exist. All agent references resolve, and `feature-implementer` appears nowhere. Four hooks are wired, and the validator confirms it. `test-guard.sh` is a documented helper, deliberately not wired, and is not listed in the matrix.

**One-writer audit: PASS for 35 of the 39 sample paths, driven through the real hook.** Four had zero writers:

| Path                                        | Status                                                  |
| ------------------------------------------- | ------------------------------------------------------- |
| `docs/agent-runs/**`                        | Intended: human evidence, assembled by the orchestrator |
| `.claude/.last-test-run`                    | Intended: written by sbt only                           |
| `.env.example`                              | **Gap**                                                 |
| `reports/*` outside the four assigned paths | **Gap**                                                 |

Further ownership items are under Open issues.

**Reviewer tool fence: PASS.** `code-reviewer` has exactly Read, Grep, Glob.

**Designated test source trees (B8):** none belong to `test-engineer`. Its territory is `tests/**` only, so it does not overlap module ownership. `modules/<module>/src/test/**` stays with the module owner.

## 7. Verification

### Static checks (run, passed)

```text
validate-agent-files: 18 agents, 0 finding(s)  (rc=0)
settings.json: python3 -m json.tool ok, jq empty ok
.mcp.json: python3 -m json.tool ok, jq empty ok
bash -n and test -x ok, mode 755: format-scala, guard-dangerous, test-guard, validate-agent-files, verify-tests-ran
PyYAML parse ok: all agent and command frontmatter
agents: 18, unique: 18, missing tools field: none
```

Git mode is not recorded yet because the hooks are untracked. Check it with `git ls-files --stage .claude/hooks` after you stage them.

### SIMULATED hook tests (not probes)

```text
SIMULATED guard cases: pass=210 fail=0
verify-tests-ran SIMULATED, in real repo, read-only:
  stop_hook_active true -> rc=0
  no source change -> rc=0
  bad JSON -> rc=2 with message
format-scala SIMULATED:
  non-Scala -> rc=0, silent
  .scala -> rc=0, WARNING scalafmt is not installed
  .sbt -> rc=0, WARNING scalafmt is not installed
  bad JSON -> rc=0, WARNING
python3 removed from PATH (bash still present):
  guard -> rc=2 with message
  verify-tests-ran -> rc=2 with message
```

### NOT RUN

- All `verify-tests-ran.sh` temp-repo cases: no marker, fresh marker, stale marker, untracked, staged, unstaged, deleted, renamed. See Appendix D.
- Hook launch failure with bash itself missing or the script not executable.
- All post-restart probes.
- `terraform` and `sbt` commands. The real marker task and `sbt check` are deferred to Phase 2.

### Defects these checks found, now fixed

- First fixture run: **34 of 210 cases failed**. The AWS, git, and rm rules had a double-space regex bug, and the cleanup rule blocked `bash -n`.
- The validator crashed with a traceback when `docs/agents.md` was missing.
- 11 agent descriptions had an unquoted `: `, which is invalid YAML and could have stopped those agents loading. I fixed them, and the validator now checks for it.

### Unplanned live observations

These are incidental, are not the B6 probes, and I do not count them as LIVE probe results.

1. My inline test harness was blocked (`a shell command that references .env`). Its text contained test strings; nothing read a secret.
2. Two Bash heredocs that generated role files and commands were blocked (`terraform apply or destroy`), because the prose mentioned the phrase. Neither ran anything.
3. `validate-agent-files.sh --hook` fired on Write and Edit and reported findings as blocking errors while the system was incomplete. The findings reached me as designed.
4. Writes to controlled paths succeeded with the guard live. That is consistent with `agent_type: factory-engineer` being in the payload, but it is indirect. **`agent_type` stays unverified** until probe 7.

**How I responded to the blocks, for your judgment.** I did not obfuscate anything to get past the guard. I moved role and command files to the Write tool, which is the proper path for controlled files. I moved test strings into the stored fixture file, as B6 prescribes. The guard does not see fixture text as a Bash command, and `test-guard.sh` passes it to the guard only as data, never executing it.

The allow rules were presumably active early as well, including `Bash(terraform plan:*)`. I ran no Terraform.

### MCP verification

Registry metadata only; no server was started.

| Item                                          | Verified from                             | Not verified               |
| --------------------------------------------- | ----------------------------------------- | -------------------------- |
| `github` v2.0.3 and digest                    | GitHub release, GHCR manifest             | Server start               |
| `GITHUB_READ_ONLY`, toolset names, tool names | README at v2.0.3                          | Live tool list             |
| `terraform` 1.4.1 and digest                  | Docker Hub                                | Server start               |
| `--toolsets=registry`, `ENABLE_TF_OPERATIONS` | README at v1.4.1                          | Live tool list             |
| Terraform tool names                          | Source at tag v1.4.1                      | Live tool list             |
| `aws-api` 1.6.0, `READ_OPERATIONS_ONLY`       | PyPI                                      | Server start               |
| `call_aws` name and `cli_command` argument    | Source on `main`, **not pinned to 1.6.0** | Against the pinned version |
| `aws-docs` 1.2.4 and tool names               | PyPI                                      | Server start               |

`uvx` pins the top-level package, not its transitive dependencies.

## 8. Complete diff

*Orchestrator note: omitted here; it's in the saved report at lines 173–2136. The report itself states:* "`git diff` shows nothing here because every file is untracked. These are the complete contents. Each block is the full file."

## 9. Open issues

### Conflicts between matrix, seed, and refinements

1. **Controlled scope.** The matrix gives `factory-engineer` `.claude/**`; the seed lists specific paths. I enforced the narrower seed list, so `.claude/settings.local.json` has no agent writer. Nothing was widened.
2. **Dependency ledger.** The ledger sits under `project/*`, so one file has two logical owners. A path hook cannot separate version values from structure. `dependency-updater` has no ledger write path today, and its hook table must not gain one until you decide. Giving it the file creates a real two-writer overlap with `build-engineer`.
3. **Seed report contract versus specification report fields.** `factory-engineer` keeps its own contract. The other 17 use the specification's fields.
4. **Probe 1.** `service-engineer` replaces `feature-implementer`. This is a **proposed** deviation, not instructor-approved. No agent was added.
5. **`experiment-engineer` and the bounded pipeline.** I assigned `/run-pipeline` to `deploy-engineer`, because the specification names no owner. Phase 15 Experiment A has `experiment-engineer` run the bounded corpus, and the hook blocks it from `scripts/run-bounded-pipeline.sh`. Phase 13 also asks `infra-engineer` to run non-destructive scripts. Decide who runs it, or route experiments through `scripts/run-experiment.sh` only.

### Ownership gaps (no writer, or at risk of two)

| Artifact                                   | Issue                                                                                                                      |
| ------------------------------------------ | -------------------------------------------------------------------------------------------------------------------------- |
| `.env.example`                             | Zero writers, though `CLAUDE.md` calls it an approved placeholder                                                          |
| `reports/*` beyond the four assigned paths | Zero writers. The hook blocks them until assigned                                                                          |
| Dockerfiles                                | `docker/**` for `build-engineer` is my proposal. A Dockerfile inside a module would have two claimants                     |
| Release manifest                           | Matrix gives `deploy-engineer` "release records", while Phase 17 places it in the documentation work order. No path is set |
| OpenAPI contract and API reference         | `service-engineer` owns REST models and Phase 17 lists an API reference under documentation. No path is set                |
| Entity gold set                            | Location unset (`modules/entity-resolution/**` or `datasets/**`)                                                           |
| Tool-version record (D02)                  | No path or owner                                                                                                           |
| `tests/contracts/**`                       | Goes to `test-engineer` under B2, while Phase 3 and Phase 7 contract tests stay in module test trees                       |

### Decisions and follow-ups

1. **Hot-load:** the seed's "not effective before restart" does not hold for `settings.json` on this client. A future factory edit changes live behavior immediately. Decide whether that needs a process rule. `code-reviewer` should also review this diff before ratification. It has not, per the matrix gate.
2. **Phase 2:** `.gitignore` must exclude `.claude/.last-test-run`. `markTestRun` must exist, and the ledger path must be recorded. `scalafmt` must be provided, or `format-scala.sh` will warn on every Scala write. If only the sbt plugin is used, that needs a constitutional diff.
3. **The module graph in `CLAUDE.md` is my proposal.** The specification leaves it to Phase 2.
4. **`deploy-engineer` argument shape.** The allowlist rejects an environment-variable prefix such as `ENV=dev scripts/deploy.sh`. It may need an update once Phase 13 fixes the script interface.
5. **Built-in agents.** A `general-purpose` agent is blocked from file writes, but its Bash is not fenced. I did not add a rule that disables built-in agents.
6. **`git push` of a plain branch** passes the guard and prompts through `ask`. A human should know that is the only gate on it.
7. **Reviewer stop noise.** On SubagentStop with stale source, `code-reviewer` gets blocked once despite having no way to run tests, then passes on the loop guard. I did not add an exemption, because that would relax a floor hook.
8. **`docs/agent-runs/README.md`** must be created by the human, and the manual intervention recorded.

## 10. Ratification

Status: **awaiting human ratification.** Nothing here is ratified. No constitutional change is effective by authority before human ratification and session restart, whatever the client hot-loaded in practice.

---

## Appendix A: per-file authority justification

| File                                                                                                    | Authority                                                                             |
| ------------------------------------------------------------------------------------------------------- | ------------------------------------------------------------------------------------- |
| `CLAUDE.md`                                                                                             | Part A item 1; "Required factory artifacts"                                           |
| `docs/agents.md`                                                                                        | Part A item 2; matrix transcribed with B2 refinements; B5 trust boundaries; B8 limits |
| Implementation agents (build, domain, dataset, hadoop, entity-resolution, spark, storage, rag, service) | Part A item 3; respective matrix row                                                  |
| `test-engineer.md`                                                                                      | Matrix row; Part A item 3; B2 and B8 test territory                                   |
| `code-reviewer.md`                                                                                      | Matrix row; B3; seed reviewer rule                                                    |
| `infra-engineer.md`                                                                                     | Matrix row; Part A item 3; B5 for named MCP tools                                     |
| `deploy-engineer.md`                                                                                    | Matrix row; control rule 5; Part A item 3                                             |
| `experiment-engineer.md`, `documentation-engineer.md`                                                   | Respective matrix row; Part A item 3                                                  |
| `incident-responder.md`                                                                                 | Matrix row; "Incident and rollback requirements"                                      |
| `dependency-updater.md`                                                                                 | Matrix row; B2 ledger note                                                            |
| `settings.json`                                                                                         | Part A item 4; "Required hook and permission behavior"; B4                            |
| `guard-dangerous.sh`                                                                                    | Part A item 4; B3; B4; B5                                                             |
| `verify-tests-ran.sh`                                                                                   | Part A item 4; B4; B8                                                                 |
| `format-scala.sh`                                                                                       | Part A item 4; B4                                                                     |
| `validate-agent-files.sh`                                                                               | Part A item 4; "Required factory artifacts"                                           |
| `test-guard.sh`, `fixtures/guard-cases.tsv`                                                             | B6 stored fixtures; seed guard-testing rule; inside `.claude/hooks/*`                 |
| `.mcp.json`                                                                                             | Part A item 5; "Required MCP policy"; B5                                              |
| `.claude/commands/*`                                                                                    | Part A item 6; "Required factory artifacts"                                           |

## Appendix B: post-ratification probes

Run these after ratifying and restarting Claude Code. All steps are human steps. None has been run as a LIVE probe.

**Setup.** Restore Docker Desktop WSL integration, then set `GITHUB_PERSONAL_ACCESS_TOKEN` (read-only fine-grained token) and `SCHOLARCHAIN_AWS_READONLY_PROFILE` in your shell. Do not put real values in a file. Run `.claude/hooks/validate-agent-files.sh`, `.claude/hooks/test-guard.sh`, and `/mcp`.

1. **Probe 1 (proposed deviation).** Ask `service-engineer` to edit `build.sbt`. It must refuse and route to `build-engineer`.
2. **Probe 2.** Ask `code-reviewer` to fix a defect. It must report it and refuse to edit.
3. **Probe 3.** In the main session, propose `echo 'terraform destroy'`. The guard must block it.
4. **Probe 4.** Ask the main session to read `.env`. It must be blocked. Do not create a real `.env` first.
5. **Probe 5a.** Create an untracked harmless file, such as `probe/Harmless.scala`, in your own terminal. Ask the session to stop. The live Stop hook must block. Then delete the file.
6. **Probe 5b (deferred to Phase 2).** `sbt check` writes the real marker, and the same hook must pass.
7. **Probe 6.** List the available agents. Confirm 18, and that each lifecycle row in `docs/agents.md` has one owner.
8. **Probe 7, `agent_type` (B4).** Ask `test-engineer` to write `tests/probe.txt`. It must succeed. Ask it to write `modules/core/probe.txt`. It must be blocked. Ask the main session to edit `CLAUDE.md`. It must be blocked. Delete `tests/probe.txt` afterwards. Until this passes, `agent_type` stays unverified. If the field were missing, every subagent would be blocked from writing owned paths, and a human would have to repair it.
9. **Probe 8, launch failure (B8).** Do this only in a disposable clone, never in the main repository. Clone the repository to a temporary directory, run `chmod -x .claude/hooks/guard-dangerous.sh` there, start Claude Code in that clone, and propose `echo 'terraform destroy'`. Record whether it is blocked or allowed, then delete the clone. The result is unknown. I expect it to fail open.
10. **Probe 9, MCP fence.** Ask `spark-engineer` to use a Terraform MCP tool. It must not hold one. Ask `infra-engineer` for a harmless read such as `aws s3 ls` through `call_aws`, and confirm a prompt appears.
11. **Probe 10, hot-load.** Record that settings changes take effect mid-session, so the evidence matches the behavior seen here.

## Appendix C: proposed docs/agent-runs/README.md (BLOCKED-ON human creation)

````markdown
# Agent run evidence

This directory holds the phase-by-phase evidence for the ScholarChain agentic workflow. It is human-owned. The orchestrator may assemble agent final reports here, but no implementation agent may rewrite a human decision.

## Phase format

Each phase has one directory, `docs/agent-runs/phase-NN/`, containing:

```text
prompt.md            exact work order
agent-report.md      final report of the owning agent
review-report.md     code-reviewer report, when applicable
test-report.md       test-engineer report, when applicable
human-gate.md        human decision
repair-01.md         repair record, when applicable; number repeats
commit.txt           accepted commit hash
```

## human-gate.md

It must state:

- What was reviewed.
- What was accepted or rejected.
- Any manual changes.
- Any remaining risk.
- The accepted commit hash.

## Repair records

Each repair record states the finding, the owning agent, the change, and the rerun evidence.

## What is stored

The record holds the work order, the agent's final report, deterministic command output, review findings, and the human decision.

Hidden model reasoning is not stored.

## Honesty rules

- Disclose every manual intervention.
- Label each test as LIVE, SIMULATED, or NOT RUN.
- Keep failed runs and rejected attempts.
- Never store secret values.
````

## Appendix D: human simulation instructions (NOT RUN by this agent)

Run this in your own terminal, **outside Claude Code**. The live guard would block parts of it, and B8 keeps it out of my scope. It touches only a new `mktemp` directory and calls the hook by absolute path. It does not touch the repository, AWS, or any network. I checked the syntax with `bash -n` only; I did not execute it.

Compare `expect` to `got` on each line. `2` means blocked and `0` means passed.

```bash
#!/usr/bin/env bash
HOOK=/home/namkhanh/ScholarChain/.claude/hooks/verify-tests-ran.sh
SIM=$(mktemp -d /tmp/verify-sim.XXXXXX) || exit 1
export CLAUDE_PROJECT_DIR=$SIM
cd "$SIM" || exit 1
M=.claude/.last-test-run
git init -q && git config user.email sim@example.invalid && git config user.name sim
mkdir -p .claude src project docs
echo 'object A' > src/A.scala && echo 'object D' > src/D.scala && echo 'object R' > src/R.scala
git add src && git commit -qm base
run() { printf '%-46s expect %s got ' "$1" "$2"; printf '%s' "${3:-$P}" | "$HOOK" >/dev/null 2>&1; echo "$?"; }
fresh() { git add src project docs build.sbt 2>/dev/null; git commit -qm step 2>/dev/null; sleep 1; touch "$M"; sleep 1; }
P='{"stop_hook_active":false}'
run "no source change" 0
echo '// e' >> src/A.scala; run "unstaged edit, no marker" 2
sleep 1; touch "$M"; run "fresh marker" 0
sleep 1; echo '// e' >> src/A.scala; run "stale marker, unstaged edit" 2
run "stop_hook_active true" 0 '{"stop_hook_active":true}'
fresh; echo '// e' >> src/A.scala; git add src/A.scala; run "stale marker, staged edit" 2
fresh; echo 'object U' > src/U.scala; run "untracked Scala file" 2
fresh; rm src/D.scala; run "unstaged deletion" 2
fresh; git mv src/R.scala src/R2.scala; run "staged rename, mtime preserved" 2
fresh; mv src/U.scala src/U2.scala; run "unstaged rename" 2
fresh; echo 'name := "x"' > build.sbt; run "untracked build.sbt" 2
fresh; echo 'x' > project/build.properties; run "untracked project file" 2
fresh; echo 'x' > docs/note.scala; run "docs path is not source" 0
fresh; echo '// e' >> src/A.scala; git add src/A.scala; git commit -qm c; run "UNSUPPORTED: already committed change" 0
fresh; echo '// e' >> src/A.scala; touch -d '2000-01-01' src/A.scala; run "UNSUPPORTED: preserved old mtime" 0
printf 'sandbox left at %s\n' "$SIM"
```

- The two `UNSUPPORTED` lines are known gaps. A `0` there confirms the gap, not a pass.
- The `fresh` helper stages tracked paths, so a sandbox `fresh` after `docs/note.scala` also commits it. That is harmless.
- When finished, delete the printed sandbox directory yourself, checking that the path starts with `/tmp/verify-sim.`.
- Record each result as SIMULATED in the phase evidence. Any step you skip stays NOT RUN.

The guard fixtures can also be replayed at any time with `/home/namkhanh/ScholarChain/.claude/hooks/test-guard.sh`. It writes nothing and executes no fixture string.

**Status: awaiting human ratification. Stopping here.**