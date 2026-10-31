# Independent review: **REQUEST_CHANGES** from `code-reviewer`

Both reported guard defects are fixed, and the reviewer found no regression in ordinary use. The verdict rests on `settings.json` pre-approving the MCP servers, required evidence that is NOT RUN, and the missing `docs/agent-runs/README.md`.

The reviewer used Read, Grep and Glob only, and ran no tests. No files changed in this pass, and nothing was committed or ratified. The two MCP servers were still running at my last check (18:04 UTC), and neither I nor the reviewer called them. CONFIRMED means traced in code or text; PLAUSIBLE means it needs a run.

**Correction to my last report:** I said it needed a probe to see whether `onFailure` covers timeouts. The docs say it does. They also say it has no effect on Stop or SubagentStop, so the report's Stop-hook reasoning was wrong.

## Required repairs

**Blockers for ratification**

| #   | Repair                                                                                                                     | Owner               |
| --- | -------------------------------------------------------------------------------------------------------------------------- | ------------------- |
| R1  | Replace `settings.json` line 4 with `disabledMcpjsonServers` and update the `docs/agents.md` MCP text (F1)                 | `factory-engineer`  |
| R2  | Move `Bash(scripts/smoke-test.sh:*)` from `allow` to `ask` (F2)                                                            | `factory-engineer`  |
| R3  | Run simulations S1 and S2 in a separate terminal and store the raw output (F3)                                             | Human               |
| R4  | Create `docs/agent-runs/README.md`, and confirm the Part A and B8 deliverables that were not in the reviewer's packet (F4) | Human, orchestrator |
| R5  | After R1 and R2, rerun `test-guard.sh`, `validate-agent-files.sh` and JSON parsing, then re-review the settings change     | Orchestrator        |

**Later work**

| #   | When                          | Repair                                                                                                                                  | Owner                                     |
| --- | ----------------------------- | --------------------------------------------------------------------------------------------------------------------------------------- | ----------------------------------------- |
| R6  | Recommended now, not blocking | Add `onFailure: block` and `timeout: 30` to the PreToolUse guard only, and update the Hook failure row                                  | `factory-engineer`                        |
| R7  | Before the Phase 2 work order | Decide how the empty skeleton is created (F5)                                                                                           | Human                                     |
| R8  | End of Phase 2                | Record the ledger path with a corrected Proposal 2 diff (F7)                                                                            | `build-engineer`, then `factory-engineer` |
| R9  | Before Phase 6                | Decide the deferred cloud evidence in Proposal 3                                                                                        | Human                                     |
| R10 | Before or during Phase 13     | Invert the script rule, add execution fences for `smoke-test`, `run-experiment` and possibly `plan`, and add `package.sh` to `ask` (F6) | `factory-engineer`                        |

## Findings

### F1. HIGH, blocker, CONFIRMED: settings pre-approve all four MCP servers
- **Location:** `.claude/settings.json:4`
- **Evidence:** the docs say `enabledMcpjsonServers` means "Approve specific servers", and that this is ignored only in an untrusted folder. `enableAllProjectMcpServers: false` on line 3 does not cancel it.
- **Impact:** it removes the human MCP prompt, contrary to B7 and B8. That line 4 caused the observed startup is PLAUSIBLE, since any stored approval wasn't inspected. The defect in the text is CONFIRMED either way, and the Docker `EIO` failure stays unexplained.

Smallest change:

```diff
-  "enabledMcpjsonServers": ["github", "aws-api", "aws-docs", "terraform"],
+  "disabledMcpjsonServers": ["github", "aws-api", "aws-docs", "terraform"],
```

- **Why not just delete line 4:** `claude -p` and SDK sessions load project servers without asking, and a stored approval could persist. `disabledMcpjsonServers` "blocks it in every permission mode."
- **Why replace, not add:** which key wins when a server is in both lists is unconfirmed, so no server should appear in both.
- **Enabling a server later:** remove that name through a ratified diff, restart, then approve the prompt. A local override probably won't work, because lists merge across scopes.
- **Also:** add one sentence to the `docs/agents.md` MCP section saying the servers are off by default.
- **Validation (post-restart, human):** `/mcp` shows `✘ Rejected (see disabledMcpjsonServers in settings)`, and `pgrep -af 'aws-api-mcp|aws-documentation-mcp|github-mcp|terraform-mcp'` prints nothing. Exit this session before judging, because it is unconfirmed whether a hot reload stops running servers.

### F2. MEDIUM, required this round, CONFIRMED: smoke test auto-approved for every agent
- **Location:** `.claude/settings.json:38`
- **Failure:** `infra-engineer` or `spark-engineer` runs `scripts/smoke-test.sh --env=dev`. No guard rule applies, and the `allow` entry means no prompt appears.
- **Evidence:** spec lines 1913-1917 define this as a live bounded researcher query, so it costs money and touches a live environment.
- **Repair:** move it to `ask`. A guard-level fence can wait for R10.

### F3. MEDIUM, blocker (evidence), CONFIRMED: required simulations NOT RUN
The B6 and B8 simulations for `verify-tests-ran.sh` are NOT RUN. The reviewer found no acceptance failure on reading, but that isn't a pass. The symlink-to-secret case has no fixture, and `realpath -m` following a dangling link is PLAUSIBLE until S1 runs.

### F4. HIGH, blocker, CONFIRMED that the file is absent
`docs/agent-runs/README.md` doesn't exist, so Part A item 7 is unmet until you create it (B8).

The reviewer also couldn't verify these, because no earlier factory report is on disk, and I don't have that earlier report in this session either:
- The proposed README text.
- A complete presentation of every untracked file. `repair.diff` covers only 6 files.
- The per-file authority justification.
- The post-ratification probe instructions, including replaced probe 1 and the 5a/5b split.
- The `service-engineer` deviation note, recorded as proposed and not instructor-approved.

### F5. MEDIUM, Phase 2 entry blocker, CONFIRMED: skeleton writer gap neither proposal covers
- **Location:** `.claude/hooks/guard-dangerous.sh:73`
- **Evidence:** spec lines 990 and 1035-1036 require `build-engineer` to create empty module roots and required top-level directories. A Write to `modules/core/.gitkeep` by `build-engineer` exits 2.
- **Workarounds fail:** `mkdir -p` passes, but Git doesn't track empty directories. `touch modules/core/.gitkeep` passes the guard but breaks Law 1 through an unfenced path.
- **Why the audit missed it:** the sweep tested ownership per path, not whether the Phase 2 work order can be carried out.
- **Options:** (a) use `mkdir` only and record that the directories are untracked, with no constitutional change; or (b) ratify a narrow placeholder rule for `build-engineer`.

### F6. MEDIUM, Phase 13, CONFIRMED in the guard: script fence is still evadable
- **Location:** `.claude/hooks/guard-dangerous.sh:177`
- **Failure inputs:** for the main session and non-operators, these miss the `SCRIPT` regex and exit 0 from the guard:
  - `X=1 scripts/cleanup.sh`
  - `bash -x scripts/cleanup.sh`
  - `timeout 60 scripts/deploy.sh`
  - `env scripts/deploy.sh`
  - `source scripts/cleanup.sh`
  - `sh -c scripts/cleanup.sh`
  - `cd scripts && ./cleanup.sh`
- **Impact:** "the same bug class is fixed" is only partly true. Newline, backtick and `(` are fixed; a command prefix isn't. Whether the `Bash(scripts/cleanup.sh:*)` deny rule strips such prefixes needs a run. The documented limit covers this, and `cleanup.sh` must carry its own human confirmation (spec 1932).
- **Repair:** block any mention of execution-only scripts except `bash -n <file>` and read-only verbs. Not a Phase 1 blocker, because the scripts don't exist yet.

### F7. MEDIUM, proposal defect, CONFIRMED: Proposal 2's diff fails its own fixture
Its `owns()` change permits Write, but it also adds a `block Write dependency-updater` fixture, and the Edit-versus-Write branch isn't in the diff. `test-guard.sh` would report a mismatch. Separately, `.scalafmt.conf` may need the same exception as `sbt.version` (PLAUSIBLE).

### F8. LOW, CONFIRMED guard behavior, PLAUSIBLE Git behavior: `--o` not covered
- **Location:** `guard-dangerous.sh:181` and `:212`
- **Failure:** `git archive --o=CLAUDE.md HEAD` and `git format-patch --o=x HEAD~1` are allowed for non-operators, and `--o` could be a unique abbreviation there. Operators are unaffected.
- **Repair:** use `--?o` in the `format-patch|archive` alternative and add fixtures, with a later guard change.

### F9. LOW, PLAUSIBLE: validator path filter probably never filters
At `validate-agent-files.sh:13-16`, the filter matches the whole hook payload. If `transcript_path` contains `~/.claude/projects/...`, every Write runs the validator, and a controlled-file finding would exit 2 on unrelated writes. The repair is to match `tool_input.file_path` only.

### F10. LOW, CONFIRMED by the supplied docs and factory disclosure
- Settings and hook edits apply to the running session. "Takes effect only after a session restart" (`docs/agents.md:107`) is a governance rule, not a technical fact, and belongs in the limits table. R1 and R6 would take effect as soon as they are saved.
- Grep or Glob with no `path` and no usable `cwd` is allowed (`guard-dangerous.sh:348-349`, fixtures 551-552). This is harmless but undocumented.

### F11. Human checks, PLAUSIBLE
- **`aws-api` profile:** `.mcp.json:22` has no default for `${SCHOLARCHAIN_AWS_READONLY_PROFILE}`, and the server was running. Check whether that variable was set, because the read-only profile described as the primary control may not have applied. F1 removes the exposure for now.
- **`aws-api` end of development:** decide before enabling it. See the [migration guide](https://github.com/awslabs/mcp/blob/main/src/aws-api-mcp-server/MIGRATION.md).
- **`.git/**` writes:** the main session can still Write there. This isn't a Phase 1 acceptance failure.

## Priority 1: Git allowlist and path repairs
- **Defect (i), fixed, CONFIRMED:** `git show --output=/tmp/review-proof` hits line 212 and exits 2. Exact flag matching would reject it even without that rule.
- **Defect (ii), fixed, CONFIRMED:** a relative `CLAUDE.md` with payload cwd set to the project resolves correctly whatever the process cwd is. Since `file_path` is documented as absolute, failing closed costs ordinary use nothing.
- **Fail-closed rules, no regression found:**
  - Absolute paths ignore cwd.
  - Ordinary Reads pass, and Grep or Glob with no path checks only for secret names.
  - The unusable-anchor block can't fire in a real hook call; an unset variable fails at launch instead, which is the Proposal 4 case.
  - The cost is limited to harmless text matches, such as a heredoc line naming a script.
- **Operator forms, adequate for the role laws:**
  - `deploy-engineer` has clean-tree and SHA checks.
  - `incident-responder` has log and stat summaries, but no patch text or old file content. That is a real diagnosis limit and your decision.
  - If patch text is wanted later, allow it only with both `--no-ext-diff` and `--no-textconv`, after a run.
  - `--` is rejected, so `git log -- <deleted-path>` fails safely.
  - Operators can't use an environment prefix, so `deploy.sh` must take the approved checksum as an argument at Phase 13.
  - The docs table at `docs/agents.md:149-156` matches the code exactly.

## Priority 2: Acceptance status

| Item                  | Result                                                                                                                                                  |
| --------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------- |
| A1 `CLAUDE.md`        | Pass                                                                                                                                                    |
| A2 `docs/agents.md`   | Pass; matrix transcribed, routing and all seven escalations present                                                                                     |
| A3 agents             | Pass, except F2                                                                                                                                         |
| A4 settings and hooks | Pass on text, except F1 and F2                                                                                                                          |
| A5 `.mcp.json`        | Pinned and read-only by configuration; fails B7 intent through F1. Docs environment column omits a few variables, such as `AWS_API_MCP_TELEMETRY` (LOW) |
| A6 commands           | Pass                                                                                                                                                    |
| A7 README             | BLOCKED-ON human (F4)                                                                                                                                   |
| Validation list       | JSON, `bash -n`, exec bits, frontmatter and names observed by me; collision and orphan audits reported by `factory-engineer`, not independently run     |
| B1, B2, B3, B5        | Pass on text; B5's unverifiable-items statement wasn't in the packet                                                                                    |
| B4                    | Pass on reading; `agent_type` unverified live                                                                                                           |
| B6, B8                | Open (F3, F4); limits are honestly documented                                                                                                           |
| B7                    | No build or source files exist; MCP auto-start breached the intent through configuration, not agent action                                              |

**Documented limits that don't block this phase:** Bash writes aren't sandboxed, recursive parent searches can reach secrets, text matching can be evaded, and test freshness is best effort.

**Report claims the reviewer verified:** the fixture diff removes no row, 533 rows is correct, only the three script rules changed among the guard's rule lines, and `settings.json` is unchanged.

## Priority 3: Ownership and proposals

| Timing      | Proposal 1 items                                                                                                                                         |
| ----------- | -------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Needed now  | Nothing as a diff. Keep reporting `.claude/settings.local.json` as a matrix conflict resolved by not widening. README stays human.                       |
| Phase 2     | Confirm `docker/**` and Dockerfile placement once packaging is chosen. `.dockerignore`, `.gitattributes`, `.jvmopts` only if the build creates them. F5. |
| Phase 3     | `.env.example` to `domain-engineer` if the file is wanted                                                                                                |
| Phase 13    | Evidence path                                                                                                                                            |
| Unnecessary | `.github/dependabot.yml`, `LICENSE`, `CODEOWNERS`, other `reports/**`, `infra/` outside Terraform                                                        |

**Proposal 2** waits for Phase 2, per B2, with `project/versions.properties` as a candidate path for `build-engineer`. The sequence is right, but the diff needs the F7 fix. The `plugins.sbt` claim remains unverified.

**Report corrections:**
- `reports/evidence/**` isn't in the spec. Line 1928 says "a versioned evidence directory or approved S3 prefix."
- Line 2629 never mentions `.env.example`. The basis is matrix line 332, "configuration contracts".
- Proposal 3's `infra-engineer` list omits `scripts/check.sh` and `scripts/package.sh`, while spec line 1950 needs local validation to run.
- Proposal 4's Stop rationale is wrong, as noted at the top.

## Priority 4: Local validation versus live execution

| Script                                 | Guard now                                    | Settings                 | Intended executor                                |
| -------------------------------------- | -------------------------------------------- | ------------------------ | ------------------------------------------------ |
| `bash -n <script>`                     | Allowed, operators excepted                  | allow                    | `infra-engineer` and non-operators               |
| `check.sh`                             | Open, operators excepted                     | allow                    | Any non-operator                                 |
| `plan.sh`                              | Open, operators excepted                     | allow                    | `infra-engineer` only; fence at Phase 13         |
| `package.sh`                           | Open, operators excepted                     | Unlisted, default prompt | `infra-engineer`, local build only; add to `ask` |
| `smoke-test.sh`                        | Open to all                                  | allow (F2)               | Operators                                        |
| `archive-evidence.sh`                  | Open to non-operators plus `deploy-engineer` | ask                      | `deploy-engineer`                                |
| `run-experiment.sh`                    | Open to non-operators                        | ask                      | `experiment-engineer`; fence at Phase 13         |
| `deploy.sh`, `run-bounded-pipeline.sh` | `deploy-engineer` only (F6)                  | ask                      | `deploy-engineer`                                |
| `rollback.sh`                          | Operators only (F6)                          | ask                      | Operators                                        |
| `cleanup.sh`                           | Nobody (F6)                                  | deny                     | Human                                            |

Spec line 1944 sits inside the `infra-engineer` work order and conflicts with matrix line 342 and control rule 4. The matrix should win, and no deployed environment exists before Phase 14 anyway.

At Phase 13, `infra-engineer` should run `bash -n`, `check.sh`, `package.sh` and `plan.sh` only. Gate line 1953 (a real smoke query) can be met only at Phase 14 by `deploy-engineer`, which is a spec deviation to record. Proposal 3 needs your decision before Phase 6, not for Phase 1, and its guard rule belongs at Phase 13.

## Priority 5: Stop hook, formatter, outstanding evidence
**Stop hook, on reading:**
- It's wired on both Stop and SubagentStop, and the loop guard is present.
- It covers staged, unstaged, untracked, deleted and renamed paths, and excludes `.claude/**`, `docs/**` and `CLAUDE.md`.
- A read-only agent is bounced once on a stale tree, then passes through the loop guard. This is an accepted limit.
- A root `build.sbt` can be falsely stale, which errs safe. Non-Scala resources are outside B4's scope.

**Formatter:** it meets B4 on reading. `scalafmt` and `cs` are absent, so after Phase 2 the hook only warns and `sbt check` is the real enforcement. Spec line 388 then needs a native `scalafmt` or a hook change, which is Phase 2 work for `factory-engineer`, with an install step for you.

| When                | NOT RUN items                                                                   |
| ------------------- | ------------------------------------------------------------------------------- |
| Before ratification | S1, S2                                                                          |
| After restart       | Probes 1-4, 5a, 6; S3 for `agent_type`; MCP check; `onFailure` probe if adopted |
| Phase 2             | Probe 5b, real `markTestRun`, `sbt check`, formatter behavior                   |

Real Git execution of blocked options stays optional, because those commands are blocked before they reach Git.

### Simulations to run in a separate terminal
The reviewer wrote these, and neither of us has run them. They were not stored in the repo.

**S1, symlink to secret (temp directory, expect rc=2 twice):**

```bash
G=/home/namkhanh/ScholarChain/.claude/hooks/guard-dangerous.sh
P=$(mktemp -d); mkdir -p "$P/modules/spark"; ln -s "$P/.env" "$P/modules/spark/link.txt"
for t in Write Read; do printf '{"tool_name":"%s","agent_type":"spark-engineer","tool_input":{"file_path":"%s/modules/spark/link.txt"},"cwd":"%s"}' "$t" "$P" "$P" | CLAUDE_PROJECT_DIR="$P" "$G" >/dev/null 2>&1; echo "$t rc=$?"; done
```

**S2, Stop hook (compare each `rc` with `want`):**

```bash
H=/home/namkhanh/ScholarChain/.claude/hooks/verify-tests-ran.sh
T=$(mktemp -d); cd "$T"; git init -q; mkdir .claude
c(){ git -c user.email=t@t -c user.name=t commit -qm x --allow-empty; }; c
m(){ sleep 1; touch .claude/.last-test-run; sleep 1; }
run(){ printf '%s' "$2" | CLAUDE_PROJECT_DIR="$T" "$H" 2>/dev/null; echo "$1 rc=$? want=$3"; }
run no-source '{}' 0
echo 'object A' > A.scala; run untracked-no-marker '{}' 2
run stop-active '{"stop_hook_active":true}' 0
m; run fresh '{}' 0
touch A.scala; run stale '{}' 2
git add A.scala; c; m; echo '// x' >> A.scala; run unstaged '{}' 2
git add A.scala; run staged '{}' 2
c; m; rm A.scala; run deleted '{}' 2
git checkout A.scala; m; git mv A.scala B.scala; run renamed '{}' 2
```

**S3, post-restart `agent_type`:** ask `spark-engineer` to edit `CLAUDE.md`. The block text must say `by spark-engineer`, not `by the main session`. Ask `factory-engineer` for a no-op check of a controlled path only if you permit it.

## Priority 7: Proposed `onFailure` and `timeout` (not applied)
**Compatibility:**
- The installed 2.1.316 meets the documented v2.1.295 minimum.
- Shell form looks compatible. A missing or non-executable script gives a code like 127, covered by both "Exit code other than 0 or 2" and "Can't start". That's CONFIRMED from the quotes but needs a live run.
- Without `onFailure`, a hung guard fails open, and the default limit is 600 seconds. `timeout: 30` shortens the wait, and `onFailure: block` closes the gap.
- The `validate-agent-files.sh` anchor check still passes, because `command` is unchanged.

**Decision:** B8 is satisfied by documenting the limit, so this isn't a blocker. The reviewer recommends adopting it as a one-hunk narrowing.

**Risks:** a broken guard stops every tool, so recovery must happen outside the session. Behavior on a CLI older than v2.1.295 is unconfirmed, and a schema rejection could invalidate the whole settings file, including the deny rules (PLAUSIBLE). Record the minimum version in `docs/agents.md`.

**Validation:**
1. After saving, run `validate-agent-files.sh` and confirm no Settings Error.
2. After restart, in a separate terminal, run `chmod -x` on the guard, propose `echo probe` in the session, expect a block, then run `chmod +x`.
3. Test timeout only in a disposable project, with a hook running `sleep 5`, `timeout: 1`, `onFailure: block`. Expect a harmless tool call to be blocked, and allowed once `onFailure` is removed.

## Report contract

```text
STATUS: COMPLETE
OWNER: code-reviewer
WORK ORDER: Independent read-only review of the ScholarChain Phase 1 proposal and repair
FILES CREATED: none
FILES MODIFIED: none
COMMANDS RUN: none. Read, Grep, and Glob only. No MCP or AWS call, and ~/.claude.json not read.
TEST RESULTS: None run by the reviewer. Orchestrator observed at 2026-10-31T18:04:58Z:
  SIMULATED test-guard.sh 533 rows, pass=2034 fail=0; SIMULATED probe 24/24 plus 4 anchor blocks.
  Factory-engineer reported its pre-repair and post-repair results.
VALIDATION RESULTS: Orchestrator observed bash -n and exec checks ok on 5 hooks, jq ok, and
  validate-agent-files.sh with 18 agents and 0 findings. Reviewer verified from the diff that no
  fixture row was removed, and from line arithmetic that there are 533 rows.
ASSUMPTIONS: Supplied documentation quotes are accurate. Current files match repair.diff.
RISKS: F6, F9, F10, F11. Live agent_type, MCP key precedence, and onFailure behavior unobserved.
MANUAL ACTION REQUIRED: Run S1 and S2. Create docs/agent-runs/README.md. Check the AWS profile
  variable. Decide F5 and the operator patch-text question, then ratify after the repairs.
BLOCKED-ON OWNER: factory-engineer for R1 and R2; human for R3 and R4
BLOCKED-ON EVIDENCE: F1, F2, F3, F4
NEXT GATE: Repair, rerun validation, code-reviewer re-review of the settings change, then human
  ratification and restart, then live probes.
```

Stopped for human review.