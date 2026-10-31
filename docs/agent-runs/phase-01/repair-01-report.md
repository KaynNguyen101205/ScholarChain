# Phase 1 repair: both defects fixed, awaiting human review

Both reported defects are fixed, and my own re-run passes. `factory-engineer` made the repair; nothing is committed, pushed, or ratified, and the changes only narrow what's allowed. No AWS or MCP tools were called, and no sample Git command was executed. **Two boundary problems are listed under "Boundary problems" below, including that this session started two MCP servers on its own.**

## Repair diff
The full diff is 759 lines, mostly fixtures, so I've saved it to a file rather than pasting it here:

`/tmp/claude-1000/-home-namkhanh-ScholarChain/c8e5441c-1edd-464b-8427-2f05608229c2/scratchpad/repair.diff`

- **SHA-256:** `1964f226afc7c0cdd0a07e7926ddbb7cd2d24511d0a08c9ee6bc446668837df5`
- **Pre-repair snapshot:** `/tmp/claude-1000/-home-namkhanh-ScholarChain/c8e5441c-1edd-464b-8427-2f05608229c2/scratchpad/baseline`
- **Keep them:** both are in session scratch space, so copy them out if you want them kept.

| File                                                         | Change                                                                            |
| ------------------------------------------------------------ | --------------------------------------------------------------------------------- |
| `.claude/hooks/guard-dangerous.sh`                           | Git allowlist, path resolution, project anchor, script rules                      |
| `.claude/hooks/test-guard.sh`                                | Supports payload cwd, process cwd, and project dir per case                       |
| `.claude/hooks/fixtures/guard-cases.tsv`                     | Fixture rows go from 210 to 533; all 210 originals kept, header comment rewritten |
| `docs/agents.md`                                             | Enforcement limits and a new "Operator command forms" section                     |
| `.claude/agents/deploy-engineer.md`, `incident-responder.md` | One line each, pointing to those forms                                            |

`settings.json`, `.mcp.json`, `CLAUDE.md`, the commands, and the work order are unchanged.

## What changed
- **Finding 1 (Git):** operators now pass a positive allowlist checked on the raw command, with exact flags and limited operands, so abbreviations don't match.
    - Bare `git diff`, `git show HEAD`, and `git log -p` are gone, because patch output can run configured filters and external drivers.
- **Finding 2 (paths):** the docs say `file_path` is always absolute for Write, Edit, and Read, so a relative path is off-contract.
    - A relative path now resolves only against an absolute payload `cwd`, never the process cwd or project root. Otherwise it blocks, as does a leading `~`.
- **Project anchor:** the guard now blocks every tool call if `CLAUDE_PROJECT_DIR` is unset, empty, relative, `/`, or not a directory.

**Other defects found and fixed:**
- A newline or backtick let an operator chain extra commands past the one-command rule (for example `scripts/deploy.sh`, newline, `curl x`).
- `git diff --output=CLAUDE.md` passed for every caller, so any agent could overwrite a controlled file.
- A newline, backtick, or `(` hid the cleanup, rollback, and deploy scripts from their rules.
- A main-session relative write to `CLAUDE.md` was blocked or allowed depending on process cwd.
- The main session could write controlled files in a worktree copy.

## Validation (my own re-run)
| Check                                                  | Result                                              |
| ------------------------------------------------------ | --------------------------------------------------- |
| `bash -n` and `test -x` on 5 hook scripts              | all OK                                              |
| `jq empty` on `settings.json` and `.mcp.json`          | OK                                                  |
| `validate-agent-files.sh`                              | 18 agents, 0 findings                               |
| `test-guard.sh`, SIMULATED                             | 533 rows, **pass=2034 fail=0**                      |
| My own separate probe, SIMULATED                       | 24/24 as expected, including both reported payloads |
| Bad `CLAUDE_PROJECT_DIR` (unset, empty, relative, `/`) | all exit 2                                          |

**Before the repair (reported by `factory-engineer`, not re-run by me):**
- The new fixtures failed 690 of 2028 runs on the old guard, and both findings reproduced there.
- All audits passed except zero-writer gaps, which are covered in Proposal 1.

**Not shown failing first:**
- The `$()`, `;`, `>`, and `|` operator rows already passed on the old guard.
- Two main-session rows were added after the repair and never ran on the old guard.

**NOT RUN:**
- **Symlink to a secret:** the guard blocked the `ln -s` setup, and it wasn't worked around. To check it, create a dangling link in the repo to a `.env` path in a separate terminal, send a Write payload for it to the guard, expect exit 2, then delete the link.
- Real Git behaviour of the blocked options (man pages only, by instruction).
- The B6 `verify-tests-ran.sh` simulations.
- All live probes.

`agent_type` in a live payload is still unverified.

## Boundary problems
1. **Unratified config is already live.** This session loaded `.claude/settings.json`, the agents, and the guard at startup. The guard runs from disk, so the repaired, unratified version governed `factory-engineer`'s own later calls and blocked three of them. "Effective only after ratification and restart" is therefore not what actually happens.
2. **MCP servers started despite your instruction.** The session auto-started `aws-api` and `aws-docs` from `.mcp.json` at launch, and they were still running when I checked. `github` and `terraform` failed to connect because Docker couldn't be spawned. I didn't start them, call them, or stop them.
3. **`factory-engineer` broke the write boundary once.** It wrote a temporary capture file to the scratchpad, then deleted it, and disclosed this itself. I confirmed the file is gone.

## Proposals (none applied; each needs your decision)
**1. Ownership gaps**

| Path                                                           | Proposed owner                                                  |
| -------------------------------------------------------------- | --------------------------------------------------------------- |
| `.env.example`                                                 | `domain-engineer`                                               |
| `.gitattributes`, `.dockerignore`, `.jvmopts`                  | `build-engineer`                                                |
| `docker/**`, compose files                                     | Confirm `build-engineer`, with every Dockerfile under `docker/` |
| `LICENSE`, `.github/CODEOWNERS`, `.claude/settings.local.json` | Human-owned                                                     |
| `docs/agent-runs/README.md`                                    | Human-created (still BLOCKED-ON you, per B8)                    |
| `.github/dependabot.yml`                                       | `infra-engineer`, only if requested                             |
| Evidence archive                                               | `reports/deployments/evidence/<run-id>/` (no new owner)         |

Any added owned paths are widenings. No path has two writers.

**2. Dependency ledger**
- **Path:** `project/versions.properties`, data only. `sbt.version` stays in `project/build.properties` as a documented exception.
- **Sequence:** `build-engineer` creates it in Phase 2, then it goes through review, a constitutional diff, ratification, and restart. After that `dependency-updater` edits values, and only `build-engineer` changes keys.
- **Enforcement:** a path rule can't enforce "values only". That takes a guard branch comparing `old_string` and `new_string`, a key-set check, and code review. Bash writes stay best effort.
- **Phase 2 must prove:** that `plugins.sbt` can read the file; this is an unverified assumption.

**3. Bounded-pipeline execution**
- **Conflict:** the guard gives `run-bounded-pipeline.sh` only to `deploy-engineer` (phases 14–15). Spec lines 1335, 1420, 1471, and 1700 want cloud runs earlier, before any infrastructure exists. Line 1944 also has `infra-engineer` running scripts, which the matrix forbids.
- **Recommendation:**
    - `deploy-engineer` runs all bounded pipelines, and `experiment-engineer` uses only `run-experiment.sh`.
    - Module agents stay local.
    - Earlier cloud evidence is recorded as DEFERRED to Phase 15.
    - Each run gets a human-named commit, environment, account, Region, snapshot, EMR maximum, timeout, and cost ceiling.
- **You would newly need to:**
    - accept the deferral as a spec deviation, ideally with the instructor
    - ratify `experiment-engineer` starting EMR work
    - define the "approved profile"
    - ratify any storage or vector stage, since spec line 1920 covers only Hadoop and Spark
- **Also proposed:** a guard rule limiting `run-experiment.sh` to `experiment-engineer`; today any non-operator agent can run it once approved.

**4. Hook launch failure**
- **Recommendation:** add `"timeout": 30` and `"onFailure": "block"` to the PreToolUse guard only, not to Stop hooks.
- **Why it matters:** by default a hook that can't start doesn't block. An unset `CLAUDE_PROJECT_DIR` is one such case, because the hook path then fails to launch and the guard's new anchor check never runs.
- **Trade-off:** the installed CLI (2.1.316) supports it, but a broken guard would then block every tool until a human repairs it. Whether it also covers timeouts needs a probe.

## Unresolved
- **Confirm:** that operators can live without patch text from `git diff` and `git show`.
- **Confirm:** that the name rule for files outside the project is acceptable. It blocks the main session on any outside file named like a controlled file, including another project's `CLAUDE.md`, and that is what closes the worktree bypass.
- **Open fence:** the main session can still write under `.git/`, including `.git/hooks/*`. This predates the repair and isn't addressed.
- **Known limits:**
    - `git bugreport -o` and `git diagnose -o` aren't covered.
    - A Git alias or `git -c` can hide a subcommand for non-operators.
    - Harmless heredoc lines naming these scripts now get blocked.
    - MultiEdit and NotebookEdit input fields are unverified.
- **No independent review yet:** `code-reviewer` hasn't reviewed this diff, since you didn't ask for it here. I read only the guard and role-file diffs, not the `docs/agents.md`, `test-guard.sh`, or fixture changes.
- **AWS MCP deprecation:** the AWS API MCP server is entering end of development, and `.mcp.json` pins `awslabs.aws-api-mcp-server==1.6.0`. Replacing it would be a constitutional change. See the [migration guide](https://github.com/awslabs/mcp/blob/main/src/aws-api-mcp-server/MIGRATION.md).

Stopped for human review.