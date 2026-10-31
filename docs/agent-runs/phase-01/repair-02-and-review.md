# Bounded repair: **APPROVE** on R1, R2 and R6

The re-review approved this repair, but **Phase 1 is not ready to ratify yet**. The approval covers only the text of this diff, not whether the new settings work at runtime. Two blockers from the earlier review are still yours:
- **R3:** run S1 and S2.
- **R4:** create `docs/agent-runs/README.md` and confirm the Part A and B8 deliverables.

Nothing is committed, pushed or ratified, and no AWS or MCP tools were called. The human simulations were not run.

| Earlier blocker                            | Status                           |
| ------------------------------------------ | -------------------------------- |
| R1 MCP pre-approval                        | Done, approved on text           |
| R2 smoke test                              | Done, approved on text           |
| R3 S1 and S2                               | **Open, human**                  |
| R4 README and deliverables                 | **Open, human and orchestrator** |
| R5 rerun validation and re-review          | Done                             |
| R6 `onFailure` and `timeout` (recommended) | Done, approved on text           |

## Things to know
- **Running servers:** the `aws-api` and `aws-docs` processes were still running at 18:28:59 UTC, after the change. This change does not stop them.
- **Live before ratification:** these edits may already apply to this session, which would mean the guard is already running under `onFailure: block`. Nobody directly observed whether they loaded.
- **One of my checks failed:** the first structural comparison couldn't open the snapshot through `jq`, and my first hash check compared the snapshot with itself. I replaced both with a Python comparison, and its output is what I gave the reviewer. That self-comparison ran in the earlier check too, but I didn't rely on it then.
- **Settings acceptance is unproven:** "tool calls kept working" doesn't show the file was accepted, so a rejected file could silently lose the deny rules. The first live step should confirm no Settings Error appears at startup.

## Diff
The complete 67-line diff is `/tmp/claude-1000/-home-namkhanh-ScholarChain/c8e5441c-1edd-464b-8427-2f05608229c2/scratchpad/repair2.diff` (SHA-256 `6e25840b96ae18503e334eee1241f1c7cb8b1b6c4c1faa3b2d78633acda039c5`).

**`.claude/settings.json`:**

```diff
-  "enabledMcpjsonServers": ["github", "aws-api", "aws-docs", "terraform"],
+  "disabledMcpjsonServers": ["github", "aws-api", "aws-docs", "terraform"],
...
-      "Bash(scripts/smoke-test.sh:*)",        (removed from allow)
...
+      "Bash(scripts/smoke-test.sh:*)",        (added to ask)
...
-            "command": "\"$CLAUDE_PROJECT_DIR\"/.claude/hooks/guard-dangerous.sh"
+            "command": "\"$CLAUDE_PROJECT_DIR\"/.claude/hooks/guard-dangerous.sh",
+            "timeout": 30,
+            "onFailure": "block"
```

**`docs/agents.md`:**
- **Constitutional change row:** ratification is the authorization gate. Restart is still required by procedure but doesn't technically prevent earlier loading.
- **MCP section:** a new paragraph says all four servers are disabled until an explicit human gate, the setting must not be treated as stopping a running server, and whether a reload does so is unverified.
- **Hook failure row:** records the 2.1.295 minimum, that only the guard sets `onFailure`, that it has no effect on Stop or SubagentStop, that behavior still needs live validation, and that older versions are unconfirmed.

## My validation (18:28:59 UTC, CLI 2.1.316)

| Check                                      | Result                                                                           |
| ------------------------------------------ | -------------------------------------------------------------------------------- |
| Files changed against the 33-file snapshot | Only `.claude/settings.json` and `docs/agents.md`                                |
| `allow`                                    | 49 → 48, removed only the smoke-test entry                                       |
| `ask`                                      | 8 → 9, added only the smoke-test entry                                           |
| `deny`                                     | 64 → 64, no change                                                               |
| PostToolUse, Stop, SubagentStop            | Identical                                                                        |
| PreToolUse                                 | Matcher and command identical; only `timeout: 30` and `onFailure: "block"` added |
| Disabled list against `.mcp.json` servers  | Exact match; `enabledMcpjsonServers` absent                                      |
| JSON parsing, both files                   | OK                                                                               |
| `bash -n` and `test -x`, 5 scripts         | OK                                                                               |
| `validate-agent-files.sh`                  | 18 agents, 0 findings, exit 0                                                    |
| `test-guard.sh`, SIMULATED                 | 533 rows, **pass=2034 fail=0**, exit 0                                           |

**NOT RUN:** S1, S2, S3, the `chmod -x` probe, the timeout probe, all live probes, `sbt check`, and validation against `$schema`. The validator and guard suite don't exercise these three settings, so the Python comparison is the actual evidence for them.

---

## Report 1: `factory-engineer`

**STATUS: COMPLETE.** All requested edits are applied and every requested check passed. Proposal only.

1. **Summary:** repairs R1, R2 and R6 under the bootstrap case, in `settings.json` and `docs/agents.md`. F5 to F11 and R7 to R10 were not touched.
2. **Authority:** no ratified matrix exists yet. None of these changes needs matrix authority because none widens anything. The work order directed the repair but is not ratification.
3. **Files changed:** `.claude/settings.json` and `docs/agents.md`, both edited; none created or deleted.
4. **Widenings:** none.

| Change                                 | Effect              |
| -------------------------------------- | ------------------- |
| Enabled list replaced by disabled list | Narrows             |
| Smoke test moved from allow to ask     | Narrows             |
| Guard `timeout: 30` (default was 600)  | Tightens            |
| Guard `onFailure: block`               | Tightens            |
| `docs/agents.md` text                  | No authority change |

5. **Floor invariants:** all intact. Dangerous-command guards are tightened in config, with the new fields not live-tested. The rest are unchanged, including the 64 deny entries.
6. **Audits:**
   - **Collision:** PASS. 18 agents with no duplicate descriptions, though the automated check catches exact duplicates only.
   - **Orphan:** PASS. The disabled list matches `.mcp.json`, no rule appears in both allow and ask, and neither overlaps deny.
   - **One-writer:** PASS for this change. `dependency-updater` still has no writable ledger path until Phase 2.
7. **Verification:**
   - JSON, shell syntax, executable bits, the validator, and the 2034 SIMULATED runs all passed, matching my results above.
   - The guard run doesn't exercise `timeout` or `onFailure`.
   - S1 to S3, both failure probes, `sbt check`, and `$schema` validation are NOT RUN.
   - Tool calls kept working after the guard edit, which shows no misbehavior but doesn't prove the fields loaded.
8. **Complete diff:** produced by the orchestrator, linked above.
9. **Open issues:**
   1. `factory-engineer.md` lines 31 and 106 still say effective only after ratification and restart. They were out of scope, and whether to align them is your decision.
   2. `docs/agents.md` says not to treat the setting as stopping a running server, and that whether a reload does so is unverified.
   3. The MCP servers may still be running. No claim is made about their state.
   4. 17 `mcp__*` allow entries, one ask entry, the hook matcher, agent `tools` fields, and the "Granted to" column remain. Whether they have any effect while disabled is unverified.
   5. If the guard can't launch or times out, `onFailure: block` should block Bash, Edit, Write, Read, Grep and Glob alike, and you'd have to repair it outside the agent tools. Simulated runs averaged about 52 ms, so 30 seconds looks comfortable, in simulation only.
   6. `deploy-engineer` and `incident-responder` now hit an ask rule for the smoke test. How that prompt behaves for a subagent is untested.
   7. The edits may already apply before ratification.
   8. Unconfirmed and not asserted: behavior on a CLI older than 2.1.295, and whether a hot reload stops running servers.
   9. Vendor notice: the `aws-api` server says it is entering end of development. See the [migration guide](https://github.com/awslabs/mcp/blob/main/src/aws-api-mcp-server/MIGRATION.md). It is treated as unverified, and no change was made.
   10. F5 to F11 and R7 to R10 are still open.
10. **Ratification:** awaiting human ratification.

---

## Report 2: `code-reviewer` (fresh context)

**VERDICT: APPROVE**, for R1, R2, R6 and your four instructions only. This is not ratification or evidence that the new fields work at runtime. No BLOCKER, HIGH or MEDIUM findings, and the four LOW findings need no repair before ratification.

### Requirement verdicts
- **R1: SATISFIED** (CONFIRMED in text; runtime effect not observed).
  - `settings.json:3-4` has the enable key false and the four servers disabled, matching `.mcp.json`.
  - `enabledMcpjsonServers` is gone from the repository, and no `settings.local.json` exists.
  - `docs/agents.md:119` records the state and makes no "stops" claim.
  - `~/.claude.json` wasn't read, so "in neither list" holds for the repository only.
- **R2: SATISFIED** (CONFIRMED in text).
  - The entry is at `settings.json:61` in `ask` and nowhere in `allow`, and no other allow rule covers the script.
  - The guard prints nothing on exit 0, so it can't override the prompt.
  - The guard-level fence stays deferred as agreed, and spec lines 1913-1917 support the reading.
- **R6: SATISFIED** (CONFIRMED in text; behavior needs a run).
  - `settings.json:141-143` keeps the command and adds both fields, and matcher line 137 is preserved.
  - Stop, SubagentStop and PostToolUse are unchanged, and `docs/agents.md:141` is updated.

**Your instructions:** all four are met. The allow and ask changes are exactly one entry each, the deny list stays at 64, and all required statements appear at `docs/agents.md:107,119,141`.

### Findings
- **F-A, LOW, CONFIRMED: seed wording.** `factory-engineer.md:31,106` reads less precisely than `docs/agents.md:107`. It reconciles if "effective" means authorized, but the seed doesn't say so. Owner: `factory-engineer`, by your decision.
- **F-B, LOW, CONFIRMED: smoke-test text drift.** `rollback.md:19` calls running the smoke test autonomous, and `incident-responder.md:14` names approval for rollback only. This is documentation drift that fails toward prompting. Owner: `factory-engineer`.
- **F-C, LOW, CONFIRMED gap: no regression check pins these settings.** Restoring `enabledMcpjsonServers`, dropping `onFailure`, or moving the smoke test back to `allow` would still pass the validator and all 533 guard rows. `CLAUDE.md` requires a feature test per behavior change, but this repair was limited to two files. Owner: `factory-engineer`.
- **F-D, LOW, PLAUSIBLE: very large Bash commands.** A command of several hundred KB could reach the 30-second limit and be blocked. This is inferred from reading and nobody has timed it. It fails closed and is recoverable with a smaller command.

### Questions the review answered
- **Overclaiming:** none. "Disabled" describes the configuration and carries a caveat, and "stops" appears only in the negative.
- **Contradictions:**
  - `CLAUDE.md` has no conflict, and `docs/agents.md:52` still agrees.
  - F-A is the seed tension, not blocking.
  - `prompt.md:134` says hooks aren't loaded until restart, but it is historical evidence outside this diff.
  - `incident-responder.md:13` and `infra-engineer.md:14` route cloud inspection through a now-disabled server, which follows from your order.
- **Hook failure row:** accurate against the supplied quotes. It omits that a failing guard also blocks Read, Grep and Glob, which wasn't required.
- **`timeout: 30`:** compatible on reading. The guard does only local work, and the reported 52 ms average checks out. F-D is the only stress case.
- **`onFailure` on normal exits:** no bad interaction. `on_exit` converts unexpected exits to 2 and messages go to stderr, so the field adds coverage only for launch failure, timeout and hard kills.
- **Settings rejection on the installed CLI:** low risk but not excluded, and PLAUSIBLE until run. The supplied quotes don't show `"block"` directly as an enum value for command hooks.

### Report contract

```text
STATUS: COMPLETE
OWNER: code-reviewer
WORK ORDER: fresh, bounded, read-only re-review of the Phase 1 settings repair against R1, R2, R6
FILES CREATED: none
FILES MODIFIED: none
COMMANDS RUN: none. Read, Grep, and Glob only. No MCP server or AWS call.
TEST RESULTS: none run by the reviewer. Reported by the orchestrator and factory-engineer:
  validate-agent-files 18 agents, 0 findings, exit 0; SIMULATED guard cases, 533 rows,
  pass=2034 fail=0, exit 0. NOT RUN by anyone: S1, S2, S3, chmod onFailure probe, timeout probe,
  live probes, sbt check, $schema validation.
VALIDATION RESULTS: on reading, the diff matches the working files, and baseline lines are
  confirmed in baseline2. Allow 48, ask 9, deny 64, and 17 mcp__* allow entries recounted.
  repair2.diff sha256 unverified (no hash tool).
ASSUMPTIONS: supplied documentation quotes are accurate. "Effective" in the seed means authorized.
RISKS: live behavior of disabledMcpjsonServers, timeout, and onFailure is unobserved. Fail-closed
  recovery needs a human outside the agent tools. The edits may already apply unratified.
  The aws-api deprecation notice is unverified, and no action was taken.
MANUAL ACTION REQUIRED: ratification decision. After ratification and restart, confirm no Settings
  Error, then run pending probes. Decide whether F-A, F-B, and F-C go to factory-engineer.
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: human ratification and restart, then live probes
```

"BLOCKED-ON: none" applies to this bounded scope only. R3 and R4 still stand from the earlier review.

Stopped for human review.