# SubagentStop live probe

**Verdict: PASS — live SubagentStop probe in a disposable environment.**

Check label: LIVE.

This PASS covers only the observed case: one live `SubagentStop` sequence for
a temporary subagent in a disposable repository, with the background-like
behavior described below. On the missing-marker path, the copied hook blocked
the first stop and allowed the next stop through `stop_hook_active=true`.

Foreground completion behavior remains untested. This was not an sbt check
and it does not verify the complete ScholarChain configuration. This report
is an evidence record, not a new ratification, and it changes no human
decision or historical manifest.

## Source

| Item | Value |
|---|---|
| Source commit | `c3e85e3c6c5a1ea228a0eaf701f748366bb1c7ce` |
| Hook | `.claude/hooks/verify-tests-ran.sh` |
| Hook SHA-256, `HEAD` blob and disposable copy | `df8650ecccc7bc9c86eae8b7937cfdd41278b8e285c4af8dad18ef949f853325` |
| Committed `SubagentStop` entry | Equal to entry 0 of the disposable settings |
| Claude Code | 2.1.316 |
| Model | `claude-haiku-5-5` |
| Permission mode | `default` |
| Authentication | claude.ai login, `apiKeySource: none` |
| Probe session | `b517be2e-9f12-4ce3-a9fd-e8a904f1242e` |
| Subagent | `probe-sub`, agent ID `a61d67751d70e8c3b` |

## Observed results

- The first stop was blocked for a missing test marker.
- The subsequent stop was allowed by `stop_hook_active=true`.
- No sbt check ran and no test marker was created.

| Time (UTC) | Source | Observation |
|---|---|---|
| 22:42:08.128 | Observer, `events.jsonl` | `SubagentStop`, `probe-sub`, `stop_hook_active: false` |
| 22:42:08.136 | Debug log, not archived | `verify-tests-ran.sh` finished with status 2 |
| 22:42:09.836 | Observer, `events.jsonl` | `SubagentStop`, same agent ID, `stop_hook_active: true` |
| 22:42:09.842 | Debug log, not archived | `verify-tests-ran.sh` finished with status 0 |

The exit 2 stderr, as recorded in `shareable-summary.json`:

```text
BLOCKED by verify-tests-ran: stopping with source changes and no test marker
Why: 1 changed source path(s), first: src/main/scala/Probe.scala
Who may do it: the agent that changed source runs sbt check, which writes the marker through markTestRun
```

Other observations:

- Both `init` records in the stream list no MCP servers.
- The only tool call in the main stream was one `Agent` call for `probe-sub`.
- `stderr.log` was empty.
- `scholarchain-before.txt` and `scholarchain-after.txt` are byte-identical.
  They cover `HEAD`, status with ignored files, local Git config, Git hooks,
  and the test marker.
- ScholarChain's test marker was absent, and the disposable repository's
  `.claude/` directory contains no marker.

## Human-supplied terminal output, archived retrospectively

The human supplied the three lines below in ChatGPT after the run. They are
recorded here retrospectively as human-supplied terminal output. They are not
an original console log, and no console log was captured or reconstructed.

```text
claude exit: 0
ScholarChain fingerprint unchanged: yes
probe marker: absent
```

The second line agrees with the archived fingerprints, and the third agrees
with the inspection of the disposable repository. The claude exit code has no
independent archived record. The summary's `is_error: false` is consistent
with it but is a different field.

## Background-like behavior and result records

The `Agent` result returned before the subagent stopped, and the stream shows
background task records. `run_in_background` was not set on the call. The
cause was not determined.

The stream has two `result` records. Their link to the background-like
behavior is likely but was not established:

| Record | `num_turns` | `duration_ms` |
|---|---|---|
| First | 2 | 2810 |
| Second, the one kept in the summary | 1 | 1198 |

The sanitizer kept only the last record. The summary's `num_turns: 1` and
`duration_ms: 1198` therefore describe that record, not the whole run. They
are not whole-run totals, and neither record is a whole-run measure. The two
observer events are about 1.7 seconds apart, which is longer than the kept
`duration_ms`. `shareable-summary.json` is preserved unchanged.

## Correlation

No single record holds the agent identity, the exit code, and the reason.
PASS rests on linking these records:

1. **Identity:** the observer recorded `probe-sub` for both stops. The run
   had one `Agent` call and one subagent transcript.
2. **Exit 2 from the copied hook:** the debug log names the
   `verify-tests-ran.sh` command with status 2, 8 ms after the first observer
   event. The observer entry finished with status 0 in the same stop.
3. **Reason:** the stream's exit 2 `hook_response` carries the expected
   stderr. Its `hook_started` record shares the same `hook_id`.
4. **Delivery:** stream line 12 carries the block message under the
   `tool_use` ID of the `Agent` call, and later subagent records follow it.

Stream hook records carry no agent ID or command, so items 1 to 3 are linked
by session, time, and the single subagent. The debug log and stream were
inspected locally and are not archived, so a reader of this directory cannot
replay items 2 and 4 from the archived files alone.

Transcript substring count is supporting evidence only. The count of 1 does
not establish any of the three required items by itself.

## Omitted project configuration

The disposable settings contain only `hooks.SubagentStop`. These were
omitted on purpose:

- the `Stop`, `PreToolUse`, and `PostToolUse` hooks;
- `guard-dangerous.sh`, `format-scala.sh`, and `validate-agent-files.sh`;
- all project permissions;
- `.mcp.json` and the MCP settings;
- `CLAUDE.md`, `docs/agents.md`, and the project agent files.

Entry 1 of the disposable `SubagentStop` list is a probe-only observer. It
is not project wiring. `WIRING-NOTES.txt` is the note written at setup.

## Limitations

- This does not verify the complete ScholarChain configuration. It does not
  cover the `Stop` hook, a project agent role, or an interaction with the
  guard.
- Foreground completion behavior remains untested: a subagent whose result
  returns only after it stops was not exercised.
- `probe-sub` was a temporary agent supplied through `--agents`, so other
  agents are not covered.
- The block came from the missing-marker path only. The stale-marker path
  was not exercised live.
- `total_cost_usd` is a client estimate, not a billing record.
- The console output of setup was not captured. The `SETUP-PASSED` file shows
  that setup reached its final step.
- The probe ran once, on Linux under WSL2.
- The archived records contain local paths with the user name, plus session
  and agent IDs. They were kept byte-identical.
- `stop_hook_active` ended this probe through the hook's loop guard. The
  second stop did not re-check the marker.

## Archived files

Each file was compared with its source using `cmp` and is byte-identical.
`config/disposable-settings.json` was archived from the disposable
`repo/.claude/settings.json`.

| File | SHA-256 |
|---|---|
| `PROBE-LABEL.txt` | `4559d75d8dc6d0a5ce2d5bf6077e81bf177108bf8d556a0872d3f149d2e5477a` |
| `WIRING-NOTES.txt` | `0ce4f880a278cca421796973ec784661b29d904f3f362d73aa913773b21bf1af` |
| `events.jsonl` | `4794ce4833df9864c3676d323fa6ebdf1bb744cb370f05a728367252534c2624` |
| `scholarchain-before.txt` | `e8bb35c01aaf17dbe259c73720184bcd3fd2482364ad0dc6481a46074586ba7d` |
| `scholarchain-after.txt` | `e8bb35c01aaf17dbe259c73720184bcd3fd2482364ad0dc6481a46074586ba7d` |
| `shareable-summary.json` | `f9ecfd27890a094102f9a5e0091cdaf6e65144faf8fc807db69a88b168525af1` |
| `config/disposable-settings.json` | `8d52484f9c4f74fc267558413a5d917a22e1aa37a9336cecf58c88bdbbc0ba1b` |
| `config/probe-agents.json` | `638b6824e72db01dd585395cad3876fc7a87ba84ab790e51cf925fddbd7b08d0` |
| `scripts/log-subagent-stop.sh` | `1abbc8c880116a5d169c9553cf8370c649c144cc0e164491a8d6591773c1c64c` |
| `scripts/run-probe.sh` | `9eee1534cc2360a4c79ecbb749c87e6c9814b3bd0626af5eb65912144643fcf0` |
| `scripts/sanitize-evidence.py` | `425204e3af86d3b9f294388da3df702f32a9edd208151ed0084bb88235eae397` |
| `scripts/setup-probe.sh` | `235ed8789a5074dd6251a5085770a2dc4bf7357b61ebca3ca1bcb322df751e0a` |
| `scripts/snapshot-scholarchain.sh` | `c40e5da85a56e6c75b08e9e4e95abfc266d3624ef210bbc066827de4bb4157f1` |

## Withheld

These were not copied: `stream.jsonl`, `debug.log`, `stderr.log`,
`auth-mode.json`, the subagent and session transcripts, the hook copy, and
the Scala sample.

The hook is identified by its SHA-256 above, and the authentication mode is
in the Source table. No credentials were read or archived.
