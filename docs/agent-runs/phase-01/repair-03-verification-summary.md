# Repair 3 verification summary

This is a retrospective summary of observed and reported results,
not the original factory report or reviewer transcript.

## Review and simulated checks

- Claude reported code-reviewer APPROVE after REQUEST_CHANGES.
- Independent comparison applied the complete diff to the baseline;
  the resulting files matched the four current Repair 3 files.
- Independent guard regression: SIMULATED, 640 fixture rows,
  2358 passing runs, zero failures.
- Agent validator: 18 agents, zero findings.
- Human S1 rerun: SIMULATED Read and Write through a dangling symlink
  to a fake .env both blocked with the expected canonical-path reason.

## Ratification and runtime

- repair-03-human-gate.md records the human's Repair 3 ratification.
- The 40-entry Repair 3 manifest matched the supplied precommit snapshot.
- repair-03-runtime/ contains sanitized observer records and a summary.
- The --agent main-thread Read was blocked for agent_type without agent_id.
- The project code-reviewer subagent Read carried both identity fields
  and reportedly succeeded.
- The temporary probe-writer Write carried both fields and was reportedly
  blocked outside the project. The target file was absent.
- These runtime checks followed ratification and restart.

## Retained limits

SubagentStop, hook-launch failure/onFailure behavior, and individual
project MCP disabled behavior remain NOT VERIFIED live.
Real sbt check, its marker, and formatter readiness are deferred to Phase 2.
agent_id is not independently authenticated identity.
Hooks are not a filesystem sandbox. Nested Claude/--bare is outside this repair.
The fixture comment "any NUL rejects" is broader than the implementation.
Earlier probe reports describe earlier snapshots; this summary does not
retroactively change their results or establish complete runtime coverage.

Commit identity will be recorded after the commit exists.
