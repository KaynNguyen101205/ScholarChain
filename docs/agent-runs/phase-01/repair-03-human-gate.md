# Human ratification: Repair 3

Recorded at: 2026-10-31T22:06:52Z
Decision: RATIFIED for the reviewed Repair 3 snapshot.

Snapshot manifest:
54a98846e4adbc08417687a744d558d0ccf1774735d4b6418dc2a4ff038e8b48  docs/agent-runs/phase-01/repair-03-reviewed-files.sha256

I accept the reviewed caller-identity repair and its documented limits.
This supplements the original human-gate.md for the Repair 3 snapshot.

Evidence:
- Repair 3 complete diff and baseline were compared with current files.
- Reported code-reviewer APPROVE after REQUEST_CHANGES.
- Guard regression: 640 fixture rows, 2358 SIMULATED runs, zero failures.
- S1 symlink Read and Write: SIMULATED, blocked for the expected reasons.
- All 40 entries in the new manifest matched the working tree.

Accepted limits:
- agent_id is not independently authenticated identity.
- Repair 3 runtime behavior, including --agent payloads, remains unverified.
- Main sessions using --agent or the agent setting may be blocked.
- Hooks and command matching are not a filesystem sandbox.
- Nested Claude commands and --bare are outside this repair.
- SubagentStop remains unverified.
- Real sbt check and its marker are deferred to Phase 2.
- The fixture comment "any NUL rejects" overstates the implementation.
- The manifest does not cover all later evidence.
- The repaired hook was already on disk before this decision.

I authorize restart and safe local post-ratification probes.
This does not authorize AWS resources, MCP activation, cloud deployment,
or Phase 2 implementation.
Phase 1 completion and commit remain pending runtime checks and evidence review.
