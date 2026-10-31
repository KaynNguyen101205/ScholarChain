# Live agent_type diagnostic

## Method

A human ran a separate Claude Code session from the project root with
a temporary observer hook and a temporary `probe-writer` agent supplied
through `--agents`. The observer stored only event, tool, agent type,
and presence flags for agent_id and agent_type.

## Observed results

- Claude exited with code 0.
- The observer recorded an Agent event with agent_id and agent_type absent.
- The observer recorded a Write event with agent_id present and
  agent_type present as `probe-writer`.
- Claude relayed a project guard message blocking the Write outside the
  project root and identifying the caller as `probe-writer`.
- The target file did not exist after the run.
- No matching debug lines were printed by the requested filter.

Result: PASS for agent_type presence in this observed subagent Write event.

## Limits

- The test agent was supplied through `--agents`; this does not prove
  every project agent or every tool call behaves identically.
- The guard message was relayed by Claude; the sanitized observer record
  independently establishes the payload fields.
- The empty debug filter does not establish whether debug logging failed
  or simply used different wording.
- The guard reads agent_type without distinguishing a subagent using
  agent_id. A main session started with `--agent factory-engineer` may
  therefore be treated as that role according to the locally inspected
  schema and guard code. This is an untested design risk.
- SubagentStop remains NOT VERIFIED.
- Temporary diagnostic files were retained outside the repository.

## 2026-10-31 cross-reference

Added after the record above, which remains as written. "SubagentStop remains
NOT VERIFIED" was accurate for this diagnostic and is preserved as history.

A later, separate probe is recorded in `subagentstop-probe/report.md`. Its
PASS covers one observed live SubagentStop sequence for a temporary subagent
in a disposable environment, with background-like behavior, on the
missing-marker path. It does not change the result of this diagnostic.
Foreground completion behavior remains untested, and that probe does not
verify the complete ScholarChain configuration.
