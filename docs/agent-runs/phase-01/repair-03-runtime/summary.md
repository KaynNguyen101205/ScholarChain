# Repair 3 runtime checks

These checks followed human ratification and restart.

## Reported observations

- Normal main session: Read and harmless Bash command succeeded.
- Project code-reviewer: Read succeeded by its report.
- Main session started with --agent code-reviewer:
  observer recorded agent_type=code-reviewer with agent_id absent.
  Claude relayed a guard block for agent_type without agent_id.
- Project code-reviewer subagent:
  observer recorded a Read with non-empty agent_id and
  agent_type=code-reviewer; Claude reported Read succeeded.
- Temporary probe-writer subagent:
  observer recorded a Write with non-empty agent_id and
  agent_type=probe-writer; Claude relayed the project guard's
  outside-project block naming probe-writer.
- The human terminal check found no write-target.txt after the probe.

The blocked Write was the intended successful diagnostic outcome.

## Evidence limits

The copied observer JSONL files contain sanitized runtime fields.
Tool outcomes and guard messages above summarize the terminal reports;
this summary is not a verbatim transcript or a raw tool-result log.

These runs do not verify every role, tool, session mode, or write path.
SubagentStop remains NOT VERIFIED.
Real sbt check and its marker remain deferred to Phase 2.
agent_id is not independently authenticated identity.
Hooks and command matching are not a filesystem sandbox.
Nested Claude commands and --bare are outside Repair 3.
